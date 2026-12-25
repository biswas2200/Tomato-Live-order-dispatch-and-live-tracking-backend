package com.tomatolive.backend.support.internal;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/** Started by scripts/eval-support.sh. Its name keeps it out of the normal test run, because it calls the provider. */
class SupportEval {

	@Test
	void evaluate() throws Exception {
		Path folder = Path.of(".support-eval");
		String key = setting("SUPPORT_MODEL_KEY");
		EvalRun run = new EvalRun(EvalCases.load(), setting("SUPPORT_MODEL_NAME"),
				setting("SUPPORT_MODEL_THINKING").isEmpty() ? null : Boolean.valueOf(setting("SUPPORT_MODEL_THINKING")));
		if (!key.isEmpty()) {
			boolean fresh = !setting("EVAL_FRESH").isEmpty();
			try (ModelRecorder recorder = new ModelRecorder(setting("SUPPORT_MODEL_URL"), folder.resolve("recordings"), fresh)) {
				run.ask(recorder, key, setting("EVAL_ONLY"));
			}
		}
		Files.createDirectories(folder);
		Files.writeString(folder.resolve("report.txt"), run.report());
	}

	private static String setting(String name) {
		String value = System.getenv(name);
		return value == null ? "" : value;
	}

}
