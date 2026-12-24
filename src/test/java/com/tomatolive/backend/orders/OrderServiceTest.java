package com.tomatolive.backend.orders;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.tomatolive.backend.IntegrationTest;
import com.tomatolive.backend.shared.CurrentUser;
import com.tomatolive.backend.shared.Role;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

/** Creating and reading orders, through the public API. */
class OrderServiceTest extends IntegrationTest {

	private UUID outlet;
	private CurrentUser nancy;

	@BeforeEach
	void people() {
		outlet = insertOutlet();
		nancy = insertUser(Role.CUSTOMER, null);
	}

	@Test
	void aNewOrderIsPlacedAndWaitsForPayment() throws Exception {
		create(nancy, "key-1", body()).andExpect(status().isCreated())
				.andExpect(jsonPath("$.id").exists())
				.andExpect(jsonPath("$.status").value("PLACED"))
				.andExpect(jsonPath("$.payment_status").value("PENDING"))
				.andExpect(jsonPath("$.total").value(250.5))
				.andExpect(jsonPath("$.items[0].name").value("Dosa"))
				.andExpect(jsonPath("$.dropoff.lat").value(12.98));
	}

	@Test
	void theServerWorksOutTheTotalFromTheItems() throws Exception {
		create(nancy, "key-1", body().replace("\"items\"", "\"total\": 1, \"items\""))
				.andExpect(jsonPath("$.total").value(250.5));
	}

	@Test
	void aTotalWithoutItemsIsEnough() throws Exception {
		create(nancy, "key-1", "{\"restaurant_id\": \"%s\", \"total\": 99.5}".formatted(outlet))
				.andExpect(status().isCreated()).andExpect(jsonPath("$.total").value(99.5));
	}

	@Test
	void repeatingTheKeyReturnsTheSameOrder() throws Exception {
		String first = idOf(create(nancy, "key-1", body()));
		String second = idOf(create(nancy, "key-1", body()).andExpect(status().isOk())
				.andExpect(jsonPath("$.items.length()").value(2)));
		assertThat(second).isEqualTo(first);
	}

	@ParameterizedTest
	@CsvSource(delimiter = '|', textBlock = """
			"quantity": 2 | "quantity": 3
			"Tea"         | "Coffee"
			100.25        | 100.26
			77.60         | 77.61
			""")
	void theSameKeyForADifferentOrderIsRefused(String from, String to) throws Exception {
		create(nancy, "key-1", body());
		create(nancy, "key-1", body().replace(from, to)).andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSED"));
		assertThat(jdbc.sql("SELECT count(*) FROM orders").query(Long.class).single()).isEqualTo(1);
	}

	@Test
	void aRepeatWrittenDifferentlyIsStillTheSameOrder() throws Exception {
		create(nancy, "key-1", body());
		create(nancy, "key-1", body().replace("\"price\": 50", "\"price\": 50.00").replace("77.60", "77.6")
				.replace("restaurant_id", "outlet_id")).andExpect(status().isOk());
	}

	@Test
	void aTokenOfADeletedCustomerCannotOrder() throws Exception {
		jdbc.sql("DELETE FROM users WHERE id = ?").param(nancy.id()).update();
		create(nancy, "key-1", body()).andExpect(status().isUnauthorized());
	}

	@Test
	void parallelRepeatsMakeOneOrder() throws Exception {
		List<Callable<String>> calls = IntStream.range(0, 20)
				.<Callable<String>>mapToObj(i -> () -> idOf(create(nancy, "key-1", body()))).toList();
		try (var threads = Executors.newVirtualThreadPerTaskExecutor()) {
			assertThat(threads.invokeAll(calls).stream().map(f -> f.resultNow()).distinct()).hasSize(1);
		}
		assertThat(jdbc.sql("SELECT count(*) FROM orders").query(Long.class).single()).isEqualTo(1);
		assertThat(jdbc.sql("SELECT count(*) FROM order_items").query(Long.class).single()).isEqualTo(2);
	}

	@Test
	void anotherCustomerMayUseTheSameKey() throws Exception {
		String first = idOf(create(nancy, "key-1", body()));
		String other = idOf(create(insertUser(Role.CUSTOMER, null), "key-1", body()).andExpect(status().isCreated()));
		assertThat(other).isNotEqualTo(first);
	}

	@Test
	void theKeyIsRequired() throws Exception {
		postJson(nancy, "/api/orders", body()).andExpect(status().isBadRequest());
		create(nancy, " ", body()).andExpect(status().isBadRequest());
	}

	@ParameterizedTest
	@ValueSource(strings = {
			"{\"restaurant_id\": \"OUTLET\"}",
			"{\"total\": 10}",
			"{\"restaurant_id\": \"OUTLET\", \"total\": 0}",
			"{\"restaurant_id\": \"OUTLET\", \"total\": -5}",
			"{\"restaurant_id\": \"OUTLET\", \"total\": 10.123}",
			"{\"restaurant_id\": \"OUTLET\", \"items\": [{\"name\": \"Dosa\", \"price\": 10, \"quantity\": 0}]}",
			"{\"restaurant_id\": \"OUTLET\", \"items\": [{\"name\": \"Dosa\", \"price\": -1, \"quantity\": 1}]}",
			"{\"restaurant_id\": \"OUTLET\", \"items\": [{\"name\": \"Dosa\", \"quantity\": 1}]}",
			"{\"restaurant_id\": \"OUTLET\", \"items\": [null], \"total\": 10}",
			"{\"restaurant_id\": \"OUTLET\", \"total\": 10, \"dropoff\": {\"lat\": 91, \"lng\": 0}}",
			"{\"restaurant_id\": \"OUTLET\", \"total\": 10, \"dropoff\": {\"lat\": 12}}",
			"{\"restaurant_id\": \"OUTLET\", \"items\": [{\"name\": \"Dosa\", \"price\": 10, \"quantity\": 1.5}]}",
			"{\"restaurant_id\": \"OUTLET\", \"items\": [{\"name\": \"a\\u0000\", \"price\": 10, \"quantity\": 1}]}",
			"{\"restaurant_id\": \"not-an-id\", \"total\": 10}" })
	void refusesBadOrders(String bad) throws Exception {
		create(nancy, "key-1", bad.replace("OUTLET", outlet.toString())).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").exists());
		assertThat(jdbc.sql("SELECT count(*) FROM orders").query(Long.class).single()).isZero();
	}

	@Test
	void refusesAnUnknownOutlet() throws Exception {
		create(nancy, "key-1", body().replace(outlet.toString(), UUID.randomUUID().toString()))
				.andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("OUTLET_NOT_FOUND"));
	}

	@Test
	void onlyCustomersPlaceOrders() throws Exception {
		create(insertRider(outlet, 2), "key-1", body()).andExpect(status().isForbidden());
	}

	@Test
	void onlyPeopleInvolvedMayReadAnOrder() throws Exception {
		String path = "/api/orders/" + idOf(create(nancy, "key-1", body()));
		CurrentUser staff = insertUser(Role.OUTLET_STAFF, outlet);

		getAs(nancy, path).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PLACED"));
		getAs(insertUser(Role.ADMIN, null), path).andExpect(status().isOk());
		getAs(insertUser(Role.CUSTOMER, null), path).andExpect(status().isNotFound());
		getAs(insertRider(outlet, 2), path).andExpect(status().isNotFound());
		getAs(staff, path).andExpect(status().isNotFound());

		jdbc.sql("UPDATE orders SET payment_status = 'PAID'").update();
		getAs(staff, path).andExpect(status().isOk());
		getAs(insertUser(Role.OUTLET_STAFF, insertOutlet()), path).andExpect(status().isNotFound());
	}

	@Test
	void anUnknownOrMalformedIdIsRefusedCleanly() throws Exception {
		getAs(nancy, "/api/orders/" + UUID.randomUUID()).andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("ORDER_NOT_FOUND"));
		getAs(nancy, "/api/orders/abc").andExpect(status().isBadRequest());
	}

	private String body() {
		return """
				{"restaurant_id": "%s",
				 "items": [{"name": "Dosa", "price": 100.25, "quantity": 2}, {"name": "Tea", "price": 50, "quantity": 1}],
				 "dropoff": {"lat": 12.98, "lng": 77.60}}""".formatted(outlet);
	}

	private ResultActions create(CurrentUser user, String key, String body) throws Exception {
		return mvc.perform(post("/api/orders").header("Authorization", bearer(user)).header("Idempotency-Key", key)
				.contentType(MediaType.APPLICATION_JSON).content(body));
	}

	private static String idOf(ResultActions result) throws Exception {
		return JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.id");
	}

}
