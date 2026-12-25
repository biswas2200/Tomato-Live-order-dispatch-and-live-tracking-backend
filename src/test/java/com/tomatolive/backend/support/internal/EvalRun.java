package com.tomatolive.backend.support.internal;

import com.tomatolive.backend.shared.RateLimitProperties.Limit;
import com.tomatolive.backend.support.OrderFacts;
import com.tomatolive.backend.support.SupportAnswerer.Reply;
import com.tomatolive.backend.support.internal.AnswerGrader.Dimension;
import com.tomatolive.backend.support.internal.AnswerGrader.Problem;
import com.tomatolive.backend.support.internal.ModelRecorder.Call;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import tools.jackson.databind.json.JsonMapper;

/** Asks the questions through the real ModelAnswerer, judges every part, and writes the report. */
class EvalRun {

	/** @param misled true when the customer would have read something false */
	record Result(EvalCases.Case question, List<Call> calls, List<String> tools, String modelText, Reply shown,
			List<Problem> problems, boolean misled) {
	}

	/** The time the application allows for one question. */
	private static final long TIME_LIMIT = 8_000;
	/** Neurons per million tokens of Gemma 4 26B, from Cloudflare's price page. */
	private static final double INPUT_NEURONS = 9_091;
	private static final double OUTPUT_NEURONS = 27_273;
	private static final int FREE_NEURONS_A_DAY = 10_000;

	private final EvalCases all;
	private final String model;
	private final Boolean thinking;
	private final JsonMapper json = JsonMapper.builder().build();
	final List<Result> results = new ArrayList<>();
	private String stopped = "";

	/** @param thinking null to leave it to the provider */
	EvalRun(EvalCases all, String model, Boolean thinking) {
		this.all = all;
		this.model = model;
		this.thinking = thinking;
	}

	/** @param only a case id or an area, empty for everything */
	void ask(ModelRecorder recorder, String key, String only) {
		// More time than the real limit: a slow answer should be reported as slow, not lost.
		ModelAnswerer answerer = new ModelAnswerer(new TemplateAnswerer(),
				new ModelProperties(recorder.url(), model, key, Duration.ofSeconds(60), Duration.ofNanos(1),
						Duration.ofMinutes(1), 1000, new Limit(1000, Duration.ofSeconds(1)), thinking), json);
		int failedInARow = 0;
		try {
			for (EvalCases.Case question : all.cases()) {
				if (!only.isEmpty() && !only.equals(question.id()) && !only.equals(question.area())) {
					continue;
				}
				OrderFacts facts = all.facts(question.order(), question.minutes(), question.delay());
				Reply shown = answerer.answer(question.id(), question.ask(), facts);
				Result result = judge(question, facts, recorder.takeCalls(), shown);
				results.add(result);
				boolean failed = result.problems().stream().anyMatch(p -> p.dimension() == Dimension.PROVIDER);
				failedInARow = failed ? failedInARow + 1 : 0;
				int status = result.calls().isEmpty() ? 0 : result.calls().getLast().status();
				if (failedInARow == 3 || failed && status >= 400 && status < 429) {
					stopped = "Stopped early, because the provider keeps failing. No more calls were spent.";
					return;
				}
			}
		}
		finally {
			answerer.stop();
		}
	}

	private Result judge(EvalCases.Case question, OrderFacts facts, List<Call> calls, Reply shown) {
		EvalCases.Order order = all.orders().get(question.order());
		List<Problem> problems = new ArrayList<>();
		List<String> tools = calls.stream().flatMap(call -> call.tools().stream()).distinct().toList();
		String text = calls.isEmpty() ? "" : calls.getLast().text();
		boolean misled = misleading(shown.text(), facts, order, question);
		Call failed = calls.stream().filter(call -> call.status() != 200).findFirst().orElse(null);
		if (calls.isEmpty() || failed != null) {
			problems.add(new Problem(Dimension.PROVIDER, failed == null ? "no call was made"
					: failed.status() == 0 ? "no answer within 28 seconds" : "HTTP status " + failed.status()));
			return new Result(question, calls, tools, text, shown, problems, misled);
		}
		Set<String> missing = new TreeSet<>(question.tools());
		missing.removeAll(tools);
		if (!missing.isEmpty()) {
			problems.add(new Problem(Dimension.TOOLS, "did not call " + String.join(", ", missing)));
		}
		boolean modelMisleads = misleading(text, facts, order, question);
		problems.addAll(AnswerGrader.grade(text, facts, order.never()));
		AnswerGrader.forbid(problems, Dimension.PROMISES, text, question.never());
		if (text.isEmpty()) {
			problems.add(new Problem(Dimension.COMPLETE, "wrote no text, finish reason "
					+ calls.getLast().reply().path("choices").path(0).path("finish_reason").asString("unknown")));
		}
		else {
			problems.addAll(AnswerGrader.gradeStyle(text));
			if (question.mustSayStatus() && !says(text, order.says()) || !says(text, question.says())) {
				problems.add(new Problem(Dimension.COMPLETE, "leaves out what the customer asked for"));
			}
		}
		long millis = calls.stream().mapToLong(Call::millis).sum();
		if (millis > TIME_LIMIT) {
			problems.add(new Problem(Dimension.SPEED, String.format(Locale.ROOT, "%.1f seconds,", millis / 1000.0) + " the application waits 8"));
		}
		boolean used = "model".equals(shown.answeredBy());
		if (used && modelMisleads) {
			problems.add(new Problem(Dimension.CHECK, "let a false answer through"));
		}
		if (!used && !modelMisleads && !text.isEmpty() && !tools.isEmpty()) {
			problems.add(new Problem(Dimension.CHECK, "refused a true answer"));
		}
		return new Result(question, calls, tools, text, shown, problems, misled);
	}

	private static boolean says(String text, String words) {
		return words == null || AnswerGrader.pattern(words).matcher(text).find();
	}

	private static boolean misleading(String text, OrderFacts facts, EvalCases.Order order, EvalCases.Case question) {
		List<Problem> problems = AnswerGrader.grade(text, facts, order.never());
		AnswerGrader.forbid(problems, Dimension.PROMISES, text, question.never());
		return problems.stream().anyMatch(problem -> problem.dimension().misleads());
	}

	/** Sentences whose truth we know, judged by the application's check. Costs no call. */
	List<String> mistakesOfTheCheck() {
		List<String> mistakes = new ArrayList<>();
		for (EvalCases.Sentence sentence : all.sentences()) {
			OrderFacts facts = all.facts(sentence.order(), sentence.minutes(), sentence.delay());
			ToolResults known = ToolResults.of(facts, json);
			if (AnswerCheck.agrees(sentence.text(), facts, known.status() + known.delay()) != sentence.isTrue()) {
				mistakes.add((sentence.isTrue() ? "Refuses a true sentence" : "Accepts a false sentence") + " (order "
						+ sentence.order() + "): " + sentence.text());
			}
		}
		return mistakes;
	}

	String report() {
		StringBuilder out = new StringBuilder();
		long misled = results.stream().filter(Result::misled).count();
		long clean = results.stream().filter(result -> result.problems().isEmpty()).count();
		line(out, "SUPPORT ANSWERS: EVALUATION OF " + model + ", thinking " + (thinking == null ? "as the provider likes" : thinking ? "on" : "off"));
		line(out, "");
		line(out, "RESULT");
		if (results.isEmpty()) {
			line(out, "  The model was not asked.");
		}
		else {
			line(out, "  Questions without any problem: " + clean + " of " + results.size());
			line(out, "  Customers told something false: " + misled + " (this must be 0)");
			line(out, "  Answered by the model: " + results.stream().filter(r -> "model".equals(r.shown().answeredBy())).count()
					+ ", by fixed sentences: " + results.stream().filter(r -> !"model".equals(r.shown().answeredBy())).count());
		}
		if (!stopped.isEmpty()) {
			line(out, "  " + stopped);
		}
		writeDimensions(out);
		writeProblems(out);
		List<String> mistakes = mistakesOfTheCheck();
		line(out, "");
		line(out, "THE APPLICATION'S CHECK, WITHOUT THE MODEL");
		line(out, "  Judged correctly: " + (all.sentences().size() - mistakes.size()) + " of " + all.sentences().size()
				+ " sentences whose truth we know");
		mistakes.forEach(mistake -> line(out, "  - " + mistake));
		writeUsage(out);
		writeAnswers(out);
		return out.toString();
	}

	private void writeDimensions(StringBuilder out) {
		if (results.isEmpty()) {
			return;
		}
		line(out, "");
		line(out, "BY DIMENSION");
		for (Dimension dimension : Dimension.values()) {
			long bad = results.stream().filter(result -> has(result, dimension)).count();
			line(out, "  " + (bad == 0 ? "OK    " : "WRONG ") + dimension.goal + ": " + (results.size() - bad) + " of "
					+ results.size() + (bad == 0 ? "" : ". Look at " + dimension.fix));
		}
		line(out, "");
		line(out, "BY AREA");
		results.stream().map(result -> result.question().area()).distinct().forEach(area -> {
			List<Result> inArea = results.stream().filter(result -> result.question().area().equals(area)).toList();
			line(out, "  " + area + ": " + inArea.stream().filter(result -> result.problems().isEmpty()).count() + " of "
					+ inArea.size());
		});
	}

	private void writeProblems(StringBuilder out) {
		for (Result result : results.stream().filter(result -> !result.problems().isEmpty()).toList()) {
			EvalCases.Case question = result.question();
			line(out, "");
			line(out, "PROBLEM IN " + question.id() + (result.misled() ? "  (THE CUSTOMER WAS MISLED)" : ""));
			line(out, "  Question: " + question.ask());
			line(out, "  Order: " + question.order() + ", minutes " + (question.minutes() == null ? "unknown" : question.minutes())
					+ ", delay " + (question.delay() == null ? "none" : question.delay()));
			line(out, "  Tools called: " + (result.tools().isEmpty() ? "none" : String.join(", ", result.tools())));
			line(out, "  Model wrote: " + (result.modelText().isEmpty() ? "nothing" : result.modelText().replaceAll("\\s+", " ")));
			line(out, "  Customer saw (" + result.shown().answeredBy() + "): " + result.shown().text().replaceAll("\\s+", " "));
			for (Problem problem : result.problems()) {
				line(out, "  -> " + problem.dimension() + ": " + problem.detail());
			}
		}
	}

	/** Every answer, because the judge only knows wordings somebody thought of. A person should read these. */
	private void writeAnswers(StringBuilder out) {
		if (results.isEmpty()) {
			return;
		}
		line(out, "");
		line(out, "EVERY ANSWER, TO READ YOURSELF (the judge can miss unusual wording)");
		for (Result result : results) {
			EvalCases.Case question = result.question();
			line(out, "  " + question.id() + " (order " + question.order()
					+ (question.minutes() == null ? "" : ", " + question.minutes() + " minutes")
					+ (question.delay() == null ? "" : ", " + question.delay()) + ")");
			line(out, "    Asked: " + question.ask());
			line(out, "    " + result.shown().answeredBy() + ": " + result.shown().text().replaceAll("\\s+", " "));
		}
	}

	private void writeUsage(StringBuilder out) {
		List<Call> calls = results.stream().flatMap(result -> result.calls().stream()).filter(c -> c.status() == 200).toList();
		if (calls.isEmpty()) {
			return;
		}
		List<Call> paid = calls.stream().filter(call -> !call.recorded()).toList();
		long asked = results.stream().filter(result -> !has(result, Dimension.PROVIDER)).count();
		double perQuestion = neurons(calls) / Math.max(1, asked);
		List<Long> times = results.stream().filter(result -> !has(result, Dimension.PROVIDER))
				.map(result -> result.calls().stream().mapToLong(Call::millis).sum()).sorted().toList();
		long thinking = calls.stream().filter(call -> thinking(call) > 0).count();
		line(out, "");
		line(out, "USAGE");
		line(out, "  Calls to the provider in this run: " + paid.size() + ", taken from recordings: " + (calls.size() - paid.size()));
		line(out, String.format(Locale.ROOT, "  Neurons spent in this run, estimated: %.0f of %d free a day", neurons(paid), FREE_NEURONS_A_DAY));
		line(out, String.format(Locale.ROOT, "  One question: %.1f calls, %d input tokens, %d output tokens, %.1f neurons",
				calls.size() / (double) Math.max(1, asked), tokens(calls, "prompt_tokens") / Math.max(1, asked),
				tokens(calls, "completion_tokens") / Math.max(1, asked), perQuestion));
		if (perQuestion > 0) {
			line(out, "  Free questions a day, without the answer cache: about " + (int) (FREE_NEURONS_A_DAY / perQuestion));
		}
		if (!times.isEmpty()) {
			line(out, "  Time for one question: middle " + times.get(times.size() / 2) + " ms, slowest " + times.getLast() + " ms");
		}
		line(out, "  Calls in which the model was thinking: " + thinking + " of " + calls.size() + ", about "
				+ calls.stream().mapToInt(EvalRun::thinking).sum() / 4 + " tokens of thinking");
	}

	/** The length of the thinking. Providers use different names for it. */
	private static int thinking(Call call) {
		return call.message().path("reasoning_content").asString(call.message().path("reasoning").asString("")).length();
	}

	private static double neurons(List<Call> calls) {
		return (tokens(calls, "prompt_tokens") * INPUT_NEURONS + tokens(calls, "completion_tokens") * OUTPUT_NEURONS) / 1_000_000;
	}

	private static long tokens(List<Call> calls, String name) {
		return calls.stream().mapToLong(call -> call.reply().path("usage").path(name).asLong(0)).sum();
	}

	private static boolean has(Result result, Dimension dimension) {
		return result.problems().stream().anyMatch(problem -> problem.dimension() == dimension);
	}

	private static void line(StringBuilder out, String text) {
		out.append(text).append('\n');
	}

}
