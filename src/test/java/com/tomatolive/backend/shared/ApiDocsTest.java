package com.tomatolive.backend.shared;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.jayway.jsonpath.DocumentContext;
import com.jayway.jsonpath.JsonPath;
import com.tomatolive.backend.IntegrationTest;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** A reader of /docs can follow the life of an order from top to bottom, without knowing the code. */
class ApiDocsTest extends IntegrationTest {

	private static final List<String> PUBLIC = List.of("createTestPeople", "logIn", "signUpCustomer", "signUpRider",
			"receivePayment");

	private DocumentContext docs;

	private record Endpoint(String path, Map<String, Object> details) {

		String id() {
			return (String) details.get("operationId");
		}

		@SuppressWarnings("unchecked")
		Map<String, Object> responses() {
			return (Map<String, Object>) details.get("responses");
		}

	}

	@BeforeEach
	void readDocs() throws Exception {
		docs = JsonPath.parse(mvc.perform(get("/v3/api-docs")).andReturn().getResponse().getContentAsString());
	}

	@Test
	void endpointsFollowTheLifeOfAnOrder() {
		assertThat(docs.<List<String>>read("$.tags[*].name")).containsExactly("1. Get a token", "2. Order and pay",
				"3. Move the order along", "4. Find a rider", "5. Hand over", "6. Watch and ask");
		assertThat(endpoints()).extracting(Endpoint::id).containsExactly("createTestPeople", "logIn", "signUpCustomer",
				"signUpRider", "approveRider", "placeOrder", "receivePayment", "readOrder", "changeStatus",
				"reportPosition", "listOffers", "acceptOffer", "declineOffer", "deliverWithCode", "resendCode",
				"trackOrder", "askSupport");
	}

	@Test
	void everyEndpointSaysWhatItDoesWhoMayUseItAndWhatCanGoWrong() {
		List<String> groups = docs.read("$.tags[*].name");
		assertThat(endpoints()).allSatisfy(endpoint -> {
			assertThat((String) endpoint.details().get("summary")).isNotBlank();
			assertThat((String) endpoint.details().get("description")).startsWith("**Who:** ");
			assertThat(groups).containsAll(tagsOf(endpoint)).hasSizeGreaterThan(1);
			assertThat(tagsOf(endpoint)).hasSize(1);
			assertThat(endpoint.responses().keySet()).anyMatch(code -> code.startsWith("2"))
					.anyMatch(code -> code.startsWith("4"));
		});
	}

	@Test
	void onlyEndpointsThatNeedATokenShowALock() {
		assertThat(endpoints()).allSatisfy(endpoint -> {
			boolean open = PUBLIC.contains(endpoint.id());
			assertThat(List.of().equals(endpoint.details().get("security"))).as(endpoint.id()).isEqualTo(open);
			if (!open) {
				assertThat(endpoint.responses()).containsKey("401");
			}
		});
	}

	@Test
	void theRoleComesFromTheRuleInTheCode() {
		assertThat(descriptionOf("placeOrder")).startsWith("**Who:** customer.");
		assertThat(descriptionOf("acceptOffer")).startsWith("**Who:** rider.");
		assertThat(descriptionOf("approveRider")).startsWith("**Who:** outlet staff or admin.");
		assertThat(descriptionOf("logIn")).startsWith("**Who:** anybody, without a token.");
	}

	@Test
	void refusalsNameTheirCodes() {
		assertThat(responseText("changeStatus", "409")).contains("PAYMENT_REQUIRED", "ILLEGAL_TRANSITION",
				"OTP_REQUIRED");
		assertThat(responseText("acceptOffer", "409")).contains("OFFER_EXPIRED", "RIDER_FULL");
		assertThat(responseText("placeOrder", "404")).contains("OUTLET_NOT_FOUND");
		assertThat(JsonPath.<Map<String, Object>>read(endpoint("acceptOffer").responses(),
				"$.409.content['application/problem+json'].example")).containsEntry("status", 409)
				.containsEntry("code", "OFFER_EXPIRED").containsEntry("detail", "the 30 seconds are over");
		assertThat(docs.<Map<String, Object>>read("$.components.schemas.Problem.properties")).containsKeys("status",
				"detail", "code", "errors");
	}

	@Test
	void theGuideShowsBothWaysAndNamesOnlyRealPaths() {
		String guide = docs.read("$.info.description");
		assertThat(guide).contains("Way A", "Way B");
		List<String> named = Pattern.compile("(?:GET|POST) (/api/[\\w/{}-]+)").matcher(guide).results()
				.map(match -> match.group(1)).toList();
		assertThat(named).hasSizeGreaterThan(10);
		assertThat(docs.<Map<String, Object>>read("$.paths").keySet()).containsAll(named);
	}

	/** The brief's own example of a test order must work exactly as the docs print it. */
	@Test
	void examplesOfTheDocsAreAccepted() throws Exception {
		String people = postJson("/api/eval/actors", example("createTestPeople", "Way A")).andReturn().getResponse()
				.getContentAsString();
		assertThat(JsonPath.<List<Object>>read(people, "$.riders")).hasSize(1);
		String outlet = JsonPath.read(people, "$.restaurants[0].id");
		String order = example("placeOrder", "Way A").replace("paste-the-restaurant-id", outlet);
		var answer = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/orders")
				.header("Authorization", "Bearer " + JsonPath.<String>read(people, "$.customers[0].token"))
				.header("Idempotency-Key", "docs").contentType("application/json").content(order)).andReturn()
				.getResponse();
		assertThat(answer.getStatus()).as(answer.getContentAsString()).isEqualTo(201);
	}

	private List<Endpoint> endpoints() {
		List<Endpoint> found = new ArrayList<>();
		docs.<Map<String, Map<String, Map<String, Object>>>>read("$.paths")
				.forEach((path, methods) -> methods.values().forEach(details -> found.add(new Endpoint(path, details))));
		return found;
	}

	private Endpoint endpoint(String id) {
		return endpoints().stream().filter(endpoint -> id.equals(endpoint.id())).findFirst().orElseThrow();
	}

	@SuppressWarnings("unchecked")
	private static List<String> tagsOf(Endpoint endpoint) {
		return (List<String>) endpoint.details().get("tags");
	}

	private String descriptionOf(String id) {
		return (String) endpoint(id).details().get("description");
	}

	private String responseText(String id, String status) {
		return String.valueOf(endpoint(id).responses().get(status));
	}

	private String example(String id, String name) {
		Map<String, Object> examples = JsonPath.read(endpoint(id).details(),
				"$.requestBody.content['application/json'].examples");
		return examples.entrySet().stream().filter(entry -> entry.getKey().startsWith(name)).findFirst()
				.map(entry -> JsonPath.parse(JsonPath.<Object>read(entry.getValue(), "$.value")).jsonString())
				.orElseThrow();
	}

}
