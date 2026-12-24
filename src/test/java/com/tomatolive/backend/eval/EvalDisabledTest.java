package com.tomatolive.backend.eval;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.tomatolive.backend.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

/** Without the environment flag, the hook does not exist. */
@TestPropertySource(properties = "eval.enabled=false")
class EvalDisabledTest extends IntegrationTest {

	@Test
	void theHookIsNotFound() throws Exception {
		postJson("/api/eval/actors", "{\"riders\": 1, \"near\": {\"lat\": 1, \"lng\": 1}}")
				.andExpect(status().isNotFound());
	}

}
