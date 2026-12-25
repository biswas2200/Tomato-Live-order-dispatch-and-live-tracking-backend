package com.tomatolive.backend.support.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/** The evaluation is only worth something when its judge is right. */
class AnswerGraderTest {

	private static final EvalCases ALL = load();

	static Stream<EvalCases.Sentence> sentences() {
		return ALL.sentences().stream();
	}

	@ParameterizedTest
	@MethodSource("sentences")
	void theJudgeKnowsTrueFromFalse(EvalCases.Sentence sentence) {
		var problems = AnswerGrader.grade(sentence.text(),
				ALL.facts(sentence.order(), sentence.minutes(), sentence.delay()), ALL.orders().get(sentence.order()).never());
		assertThat(problems.isEmpty()).as("%s %s", sentence, problems).isEqualTo(sentence.isTrue());
	}

	static Stream<EvalCases.Case> cases() {
		return ALL.cases().stream();
	}

	/** The fixed sentences are true for every order, so the judge must accept them too. */
	@ParameterizedTest
	@MethodSource("cases")
	void fixedSentencesAreAccepted(EvalCases.Case question) {
		var facts = ALL.facts(question.order(), question.minutes(), question.delay());
		String text = new TemplateAnswerer().answer("", question.ask(), facts).text();
		assertThat(AnswerGrader.grade(text, facts, ALL.orders().get(question.order()).never())).as(text).isEmpty();
		assertThat(AnswerGrader.gradeStyle(text)).isEmpty();
	}

	private static EvalCases load() {
		try {
			return EvalCases.load();
		}
		catch (IOException e) {
			throw new java.io.UncheckedIOException(e);
		}
	}

}
