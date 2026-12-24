package com.tomatolive.backend.shared;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.tomatolive.backend.IntegrationTest;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpMethod;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/** What anybody can reach: the docs, and nothing that needs a token. */
class PublicSurfaceTest extends IntegrationTest {

	private static final Set<String> PUBLIC = Set.of("/api/auth/signup/customer", "/api/auth/signup/rider",
			"/api/auth/login", "/api/payments/webhook", "/api/eval/actors");

	@Autowired
	@Qualifier("requestMappingHandlerMapping")
	RequestMappingHandlerMapping mappings;

	@Test
	void everyOtherEndpointNeedsAToken() throws Exception {
		List<String> checked = new ArrayList<>();
		for (var mapping : mappings.getHandlerMethods().keySet()) {
			for (String path : mapping.getPatternValues()) {
				if (!path.startsWith("/api/") || PUBLIC.contains(path)) {
					continue;
				}
				String method = mapping.getMethodsCondition().getMethods().iterator().next().name();
				String concrete = path.replaceAll("\\{\\w+}", "00000000-0000-0000-0000-000000000001");
				mvc.perform(request(HttpMethod.valueOf(method), concrete)).andExpect(status().isUnauthorized())
						.andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
				checked.add(path);
			}
		}
		assertThat(checked).hasSizeGreaterThanOrEqualTo(12);
	}

	@Test
	void theBareAddressOpensTheDocs() throws Exception {
		mvc.perform(get("/")).andExpect(status().isFound()).andExpect(redirectedUrl("/docs"));
	}

	/** Uptime monitors often ask with HEAD instead of GET. */
	@Test
	void monitorsCanCheckTheHealthPage() throws Exception {
		mvc.perform(head("/actuator/health/liveness")).andExpect(status().isOk());
		mvc.perform(head("/api/orders/00000000-0000-0000-0000-000000000001")).andExpect(status().isUnauthorized());
	}

	@Test
	void docsShowEveryPathOfTheContract() throws Exception {
		mvc.perform(get("/docs")).andExpect(status().isFound()).andExpect(redirectedUrl("/swagger-ui/index.html"));
		mvc.perform(get("/swagger-ui/index.html")).andExpect(status().isOk());

		Map<String, Object> paths = JsonPath.read(apiDocs(), "$.paths");
		assertThat(paths).containsKeys("/api/orders", "/api/orders/{id}", "/api/orders/{id}/status",
				"/api/orders/{id}/track", "/api/riders/{id}/location", "/api/riders/{id}/offers",
				"/api/riders/{id}/offers/{offerId}/accept", "/api/payments/webhook", "/api/eval/actors",
				"/api/support/ask", "/api/auth/login");
	}

	@Test
	void docsDescribeTokensAndHideInternals() throws Exception {
		String docs = apiDocs();
		assertThat(JsonPath.<String>read(docs, "$.components.securitySchemes.bearer.scheme")).isEqualTo("bearer");
		assertThat(docs).doesNotContain("CurrentUser");
		assertThat(JsonPath.<List<String>>read(docs, "$.paths['/api/orders'].post.parameters[*].name"))
				.containsExactly("Idempotency-Key");
		assertThat(docs).contains("restaurant_id").doesNotContain("\"restaurantId\"");
	}

	private String apiDocs() throws Exception {
		return mvc.perform(get("/v3/api-docs")).andExpect(status().isOk()).andReturn().getResponse()
				.getContentAsString();
	}

}
