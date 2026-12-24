package com.tomatolive.backend.shared;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.tomatolive.backend.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/** No request may fill the memory, whether or not it announces its size. */
class BodyLimitFilterTest extends IntegrationTest {

	private static final int LIMIT = 256 * 1024;

	@Test
	void refusesALargeBodyBeforeReadingIt() throws Exception {
		mvc.perform(post("/api/payments/webhook").contentType(MediaType.APPLICATION_JSON).content(new byte[LIMIT + 1]))
				.andExpect(status().isContentTooLarge()).andExpect(jsonPath("$.code").value("BODY_TOO_LARGE"));
		mvc.perform(post("/api/payments/webhook").contentType(MediaType.APPLICATION_JSON).content(new byte[LIMIT]))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void stopsReadingABodyOfUnknownSizeAtTheLimit() throws Exception {
		assertThat(read(LIMIT)).isEqualTo(LIMIT);
		assertThatThrownBy(() -> read(LIMIT + 1)).isInstanceOf(ApiException.class);
	}

	private static int read(int size) throws Exception {
		var request = new MockHttpServletRequest("POST", "/api/payments/webhook") {
			@Override
			public long getContentLengthLong() {
				return -1;
			}
		};
		request.setContent(new byte[size]);
		int[] count = new int[1];
		new BodyLimitFilter(null).doFilter(request, new MockHttpServletResponse(),
				(limited, response) -> count[0] = limited.getInputStream().readAllBytes().length);
		return count[0];
	}

}
