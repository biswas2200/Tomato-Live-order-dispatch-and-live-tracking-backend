package com.tomatolive.backend.support.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import org.junit.jupiter.api.Test;

class AnswerCheckTest {

	/** The sentences are in support-eval/cases.json, where each says whether it is true. */
	@Test
	void falseSentencesAreRefusedAndTrueOnesAccepted() throws IOException {
		assertThat(new EvalRun(EvalCases.load(), "", null).mistakesOfTheCheck()).isEmpty();
	}

}
