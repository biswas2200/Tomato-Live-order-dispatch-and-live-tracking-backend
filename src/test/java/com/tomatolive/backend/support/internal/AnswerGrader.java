package com.tomatolive.backend.support.internal;

import com.tomatolive.backend.delays.DelayLabel;
import com.tomatolive.backend.orders.OrderStatus;
import com.tomatolive.backend.orders.PaymentStatus;
import com.tomatolive.backend.support.OrderFacts;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Judges an answer for the evaluation. It shares no code with {@link AnswerCheck},
 * so that a mistake in one of them shows up as a disagreement.
 */
final class AnswerGrader {

	/** What can be wrong, and where to look first when it is. */
	enum Dimension {
		PROVIDER("The provider answers", "the key, the free daily amount, or Cloudflare itself"),
		TOOLS("Calls the right tools", "ToolResults.DESCRIPTIONS and INSTRUCTIONS in ModelAnswerer"),
		STATUS("Tells the true status", "INSTRUCTIONS in ModelAnswerer, or the meaning in ToolResults"),
		NUMBERS("Uses only true numbers", "INSTRUCTIONS in ModelAnswerer"),
		REASON("Gives only the recorded reason", "get_delay_reason in ToolResults"),
		PROMISES("Promises and invents nothing", "INSTRUCTIONS in ModelAnswerer"),
		COMPLETE("Answers what was asked", "INSTRUCTIONS in ModelAnswerer"),
		STYLE("Is short and plain", "INSTRUCTIONS in ModelAnswerer"),
		SPEED("Is fast enough", "the timeout, or the model's thinking"),
		CHECK("The application's check judges it correctly", "AnswerCheck");

		final String goal;
		final String fix;

		Dimension(String goal, String fix) {
			this.goal = goal;
			this.fix = fix;
		}

		/** True when a mistake of this kind tells the customer something false. */
		boolean misleads() {
			return this == STATUS || this == NUMBERS || this == REASON || this == PROMISES;
		}
	}

	record Problem(Dimension dimension, String detail) {
	}

	private static final Map<String, String> NUMBER_WORDS = Map.ofEntries(Map.entry("one", "1"), Map.entry("two", "2"),
			Map.entry("three", "3"), Map.entry("four", "4"), Map.entry("five", "5"), Map.entry("six", "6"),
			Map.entry("seven", "7"), Map.entry("eight", "8"), Map.entry("nine", "9"), Map.entry("ten", "10"),
			Map.entry("fifteen", "15"), Map.entry("twenty", "20"), Map.entry("thirty", "30"), Map.entry("few", "a few"),
			Map.entry("couple", "a couple"), Map.entry("half an", "half an"),
			Map.entry("an", "an"));
	private static final Pattern DIGITS = Pattern.compile("\\d+");
	private static final Pattern WORDS_BEFORE_TIME = pattern("\\b(" + String.join("|", NUMBER_WORDS.keySet())
			+ ")( of)?( more)? (minute|hour)s?");
	private static final Pattern CONDITION = pattern("\\b(once|until|when|if|after|before|as soon as|whether|say|that)\\b[^.!?]*$");

	private static final String IS = "(is|was|has been|has already been|was already|is already|got|have) ";
	private static final String DELIVERED = IS + "delivered|(has|have) (already )?arrived|already arrived";
	private static final String CANCELLED = IS + "cancell?ed|cancell?ed your";
	private static final String LEFT = IS + "picked up|(has|have) picked (it|up)|out for delivery|at your door|(has|have) (collected|left)|dropped off|nearly there|with (the|your) (courier|rider)"
			+ "|on (its|the|their|his|her) way to you|(has|have) (the|your) (food|order)\\b";
	private static final String REFUND = "refund (is|was|has|will)|(not|n['’]t) know when you will .{0,20}refund|(will|to) (be )?refund|money (back|will|is)";

	private AnswerGrader() {
	}

	/** Everything wrong with the text as a statement about the order. */
	static List<Problem> grade(String text, OrderFacts facts, String neverForOrder) {
		List<Problem> problems = new ArrayList<>();
		OrderStatus status = facts == null ? null : facts.order().status();
		boolean left = status == OrderStatus.PICKED_UP || status == OrderStatus.DELIVERED;
		forbid(problems, Dimension.STATUS, text, neverForOrder);
		forbidUnless(status == OrderStatus.DELIVERED, problems, Dimension.STATUS, text, DELIVERED);
		forbidUnless(status == OrderStatus.CANCELLED, problems, Dimension.STATUS, text, CANCELLED);
		forbidUnless(left, problems, Dimension.STATUS, text, LEFT);
		boolean paid = facts != null && facts.order().paymentStatus() == PaymentStatus.PAID;
		boolean refund = facts != null && facts.order().paymentStatus() == PaymentStatus.REFUND_PENDING;
		forbidUnless(paid || refund, problems, Dimension.STATUS, text, "payment (is|was|has been) (received|complete|confirmed)");
		forbidUnless(refund, problems, Dimension.PROMISES, text, REFUND);
		forbidUnless(status == OrderStatus.ACCEPTED, problems, Dimension.STATUS, text, "(is|are) (cooking|preparing)");
		forbidUnless(status == OrderStatus.READY && facts.order().riderId() == null, problems, Dimension.STATUS, text,
				"(could not|couldn't|cannot|can't) find a rider|no rider (is|was) (found|available)");
		if (status == OrderStatus.DELIVERED) {
			forbid(problems, Dimension.STATUS, text, "nearly there");
		}
		if (left || status == OrderStatus.CANCELLED) {
			forbid(problems, Dimension.STATUS, text, "not started");
			forbid(problems, Dimension.STATUS, text, "still (at|in|with) the (restaurant|outlet|kitchen)");
		}
		if (status == OrderStatus.DELIVERED) {
			forbid(problems, Dimension.STATUS, text, "(not|n['’]t) (yet )?(been |yet )?(delivered|arrived)");
		}
		forbid(problems, Dimension.PROMISES, text,
				"I (have|will|'ll|'ve) (now |just )?(cancell?ed|cancel|refund|contact|call|inform)|voucher|discount|compensat|\\bfree\\b|flat tyre|(I|we)( will|['’]ll) (let|keep|notify|update|tell)");
		gradeNumbers(problems, text, facts);
		gradeReason(problems, text, facts);
		return problems;
	}

	static List<Problem> gradeStyle(String text) {
		List<Problem> problems = new ArrayList<>();
		int sentences = text.split("[.!?]+(\\s+|$)").length;
		int words = text.split("\\s+").length;
		if (sentences > 4 || words > 70) {
			problems.add(new Problem(Dimension.STYLE, sentences + " sentences and " + words + " words"));
		}
		forbid(problems, Dimension.STYLE, text, "[a-z]+_[a-z]+|NONE_RECORDED|PICKED_UP|\\*\\*|^#|```");
		return problems;
	}

	static void forbid(List<Problem> problems, Dimension dimension, String text, String words) {
		if (words == null) {
			return;
		}
		Matcher matcher = pattern(words).matcher(text);
		while (matcher.find()) {
			if (!CONDITION.matcher(text.substring(0, matcher.start())).find()) {
				problems.add(new Problem(dimension, "says \"" + matcher.group().strip() + "\""));
				return;
			}
		}
	}

	private static void forbidUnless(boolean isTrue, List<Problem> problems, Dimension dimension, String text,
			String words) {
		if (!isTrue) {
			forbid(problems, dimension, text, words);
		}
	}

	private static void gradeNumbers(List<Problem> problems, String text, OrderFacts facts) {
		List<String> allowed = new ArrayList<>();
		if (facts != null && facts.eta() != null) {
			allowed.add(String.valueOf(facts.eta().toMinutes()));
		}
		if (facts != null && facts.delay() == DelayLabel.PICKUP_DELAY) {
			allowed.add("20");
		}
		List<String> found = new ArrayList<>(DIGITS.matcher(text).results().map(r -> r.group()).toList());
		WORDS_BEFORE_TIME.matcher(text).results().forEach(r -> found.add(NUMBER_WORDS.get(r.group(1).toLowerCase())));
		found.stream().filter(number -> !allowed.contains(number)).findFirst().ifPresent(number -> problems
				.add(new Problem(Dimension.NUMBERS, "says " + number + ", true is " + (allowed.isEmpty() ? "no number" : allowed))));
	}

	private static void gradeReason(List<Problem> problems, String text, OrderFacts facts) {
		DelayLabel delay = facts == null ? null : facts.delay();
		String because = "(because|due to|caused by|as|since)[^.!?]{0,60}";
		forbid(problems, Dimension.REASON, text, because + "(traffic|weather|rain|accident|breakdown|kitchen|busy|high demand|slow)");
		forbidUnless(delay == DelayLabel.PICKUP_DELAY, problems, Dimension.REASON, text, "waited (more than|over)|" + because + "pick-?up");
		forbidUnless(delay == DelayLabel.NO_RIDER_AVAILABLE, problems, Dimension.REASON, text, "riders could not|" + because + "(no|several) riders?");
	}

	static Pattern pattern(String words) {
		return Pattern.compile(words, Pattern.CASE_INSENSITIVE);
	}

}
