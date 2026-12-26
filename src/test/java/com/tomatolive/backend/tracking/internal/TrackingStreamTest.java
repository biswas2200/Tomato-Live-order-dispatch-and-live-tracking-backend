package com.tomatolive.backend.tracking.internal;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.tomatolive.backend.IntegrationTest;
import com.tomatolive.backend.location.LocationBuffer;
import com.tomatolive.backend.shared.CurrentUser;
import com.tomatolive.backend.shared.Role;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Scanner;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

/** The live stream over a real connection. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
		properties = { "eval.enabled=true", "background.enabled=false", "tracking.heartbeat=200ms" })
class TrackingStreamTest extends IntegrationTest {

	@LocalServerPort
	int port;

	@Autowired
	LocationBuffer buffer;

	@Autowired
	TrackingStreams streams;

	private final HttpClient http = HttpClient.newHttpClient();
	private UUID outlet;
	private CurrentUser nancy;
	private CurrentUser patrick;
	private CurrentUser staff;
	private UUID order;

	@BeforeEach
	void patrickHasNancysOrder() {
		outlet = insertOutlet();
		nancy = insertUser(Role.CUSTOMER, null);
		patrick = insertRider(outlet, 2);
		staff = insertUser(Role.OUTLET_STAFF, outlet);
		order = insertOrder(outlet, nancy, "READY", patrick);
	}

	@Test
	void sendsTheStatusFirstAndThenThePositionAndEta() throws Exception {
		try (Stream stream = open(nancy)) {
			stream.waitFor("status", 1);
			assertThat(stream.events.getFirst()).startsWith("status");
			assertThat(JsonPath.<String>read(stream.last("status"), "$.status")).isEqualTo("READY");

			ping(12.96);

			stream.waitFor("position", 1);
			stream.waitFor("eta", 1);
			assertThat(JsonPath.<Double>read(stream.last("position"), "$.lat")).isEqualTo(12.96);
			assertThat(JsonPath.<Integer>read(stream.last("eta"), "$.seconds")).isBetween(300, 1500);
		}
	}

	@Test
	void aLateSubscriberGetsTheLastKnownPosition() throws Exception {
		ping(12.96);
		try (Stream stream = open(nancy)) {
			stream.waitFor("position", 1);
			stream.waitFor("eta", 1);
		}
	}

	@Test
	void followsAnOrderFromAssignmentToDelivery() throws Exception {
		jdbc.sql("UPDATE orders SET eval = TRUE").update();
		try (Stream stream = open(nancy)) {
			stream.waitFor("status", 1);
			moveOrder(patrick, order, "PICKED_UP").andExpect(status().isOk());
			stream.waitFor("status", 2);
			assertThat(JsonPath.<String>read(stream.last("status"), "$.status")).isEqualTo("PICKED_UP");
			moveOrder(patrick, order, "DELIVERED").andExpect(status().isOk());
			stream.waitFor("status", 3);
			assertThat(JsonPath.<String>read(stream.last("status"), "$.status")).isEqualTo("DELIVERED");
			await().atMost(5, SECONDS).until(() -> stream.ended);
		}
		assertThat(streams.openStreams()).isZero();
	}

	@Test
	void aRiderAssignedAfterSubscribingIsFollowed() throws Exception {
		order = insertOrder(outlet, nancy, "READY", null);
		UUID offer = insertOffer(order, patrick, "OFFERED", 30);
		try (Stream stream = open(nancy)) {
			stream.waitFor("status", 1);
			postJson(patrick, "/api/riders/" + patrick.id() + "/offers/" + offer + "/accept", "").andExpect(status().isOk());
			stream.waitFor("status", 2);
			ping(12.96);
			stream.waitFor("position", 1);
		}
	}

	@Test
	void onlyTheCustomerReceivesTheDeliveryCode() throws Exception {
		try (Stream customer = open(nancy); Stream rider = open(patrick); Stream outletStaff = open(staff)) {
			for (Stream stream : List.of(customer, rider, outletStaff)) {
				stream.waitFor("status", 1);
			}
			moveOrder(patrick, order, "PICKED_UP").andExpect(status().isOk());

			customer.waitFor("handover_otp", 1);
			String otp = JsonPath.read(customer.last("handover_otp"), "$.otp");
			for (Stream other : List.of(rider, outletStaff)) {
				other.waitFor("status", 2);
				other.waitFor("heartbeat", 2);
				assertThat(other.events).noneMatch(event -> event.contains("handover_otp"));
			}
			postJson(patrick, "/api/orders/" + order + "/deliver", "{\"otp\": \"" + otp + "\"}").andExpect(status().isOk());
		}
	}

	/** The first customer lives 3 km south, the second 3 km north. A real trip is shorter, but this shows the difference. */
	@Test
	void theSecondCustomerOfATripSeesTheTimeWithTheFirstStop() throws Exception {
		jdbc.sql("UPDATE orders SET eval = TRUE").update();
		UUID firstStop = order;
		order = insertOrder(outlet, nancy, "PICKED_UP", patrick);
		UUID trip = UUID.randomUUID();
		for (UUID stop : new UUID[] { firstStop, order }) {
			boolean south = stop.equals(firstStop);
			jdbc.sql("""
					UPDATE orders SET status = 'PICKED_UP', trip_id = ?, trip_stop = ?, dropoff_point =
					    ST_Project(ST_SetSRID(ST_MakePoint(77.5946, 12.9716), 4326)::geography, 3000, ?) WHERE id = ?
					""").params(trip, south ? 1 : 2, south ? Math.PI : 0, stop).update();
		}
		ping(12.9716);
		try (Stream stream = open(nancy)) {
			stream.waitFor("eta", 1);
			// 9 km with the first stop, 3 km without, times 1.4, at 6 metres a second.
			assertThat(JsonPath.<Integer>read(stream.last("eta"), "$.seconds")).isBetween(2050, 2150);
			getAs(nancy, "/api/orders/" + order).andExpect(status().isOk());

			moveOrder(patrick, firstStop, "DELIVERED").andExpect(status().isOk());

			stream.waitFor("eta", 2);
			assertThat(JsonPath.<Integer>read(stream.last("eta"), "$.seconds")).isBetween(680, 720);
		}
	}

	@Test
	void anotherRidersPingIsNotShown() throws Exception {
		CurrentUser other = insertRider(outlet, 2);
		try (Stream stream = open(nancy)) {
			stream.waitFor("status", 1);
			postJson(other, "/api/riders/" + other.id() + "/location", "{\"lat\": 12.96, \"lng\": 77.59}");
			buffer.flush();
			stream.waitFor("heartbeat", 3);
			assertThat(stream.events).noneMatch(event -> event.startsWith("position"));
		}
	}

	@Test
	void strangersCannotSubscribe() throws Exception {
		assertThat(connect(insertUser(Role.CUSTOMER, null)).statusCode()).isEqualTo(404);
		assertThat(connect(insertRider(outlet, 2)).statusCode()).isEqualTo(404);
		HttpRequest noToken = HttpRequest.newBuilder(uri()).header("Accept", "text/event-stream").build();
		assertThat(http.send(noToken, HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(401);
	}

	@Test
	void aFinishedOrderSendsItsStatusAndEnds() throws Exception {
		order = insertOrder(outlet, nancy, "CANCELLED", null);
		try (Stream stream = open(nancy)) {
			stream.waitFor("status", 1);
			await().atMost(5, SECONDS).until(() -> stream.ended);
		}
	}

	@Test
	void aClientThatDisappearsIsForgotten() throws Exception {
		Stream stream = open(nancy);
		stream.waitFor("status", 1);
		assertThat(streams.openStreams()).isEqualTo(1);
		stream.close();
		await().atMost(5, SECONDS).until(() -> streams.openStreams() == 0);
	}

	private void ping(double lat) throws Exception {
		postJson(patrick, "/api/riders/" + patrick.id() + "/location", "{\"lat\": " + lat + ", \"lng\": 77.59}")
				.andExpect(status().isAccepted());
		buffer.flush();
	}

	private URI uri() {
		return URI.create("http://localhost:" + port + "/api/orders/" + order + "/track");
	}

	private HttpResponse<InputStream> connect(CurrentUser user) throws Exception {
		return http.send(HttpRequest.newBuilder(uri()).header("Authorization", bearer(user))
				.header("Accept", "text/event-stream").build(), HttpResponse.BodyHandlers.ofInputStream());
	}

	private Stream open(CurrentUser user) throws Exception {
		HttpResponse<InputStream> response = connect(user);
		assertThat(response.statusCode()).isEqualTo(200);
		assertThat(response.headers().firstValue("Content-Type").orElse("")).startsWith("text/event-stream");
		return new Stream(response.body());
	}

	/** Collects events as "name json". A heartbeat is a comment line. */
	private static final class Stream implements AutoCloseable {

		private final List<String> events = new CopyOnWriteArrayList<>();
		private final InputStream body;
		private volatile boolean ended;

		Stream(InputStream body) {
			this.body = body;
			Thread.ofVirtual().start(this::read);
		}

		private void read() {
			String name = "";
			try (Scanner lines = new Scanner(body, StandardCharsets.UTF_8)) {
				while (lines.hasNextLine()) {
					String line = lines.nextLine();
					if (line.startsWith("event:")) {
						name = line.substring(6);
					}
					else if (line.startsWith("data:")) {
						events.add(name + " " + line.substring(5));
					}
					else if (line.startsWith(":")) {
						events.add("heartbeat");
					}
				}
			}
			ended = true;
		}

		void waitFor(String name, int count) {
			await().atMost(5, SECONDS).until(() -> events.stream().filter(event -> event.startsWith(name)).count() >= count);
		}

		String last(String name) {
			return events.stream().filter(event -> event.startsWith(name + " ")).reduce((a, b) -> b).orElseThrow()
					.substring(name.length() + 1);
		}

		@Override
		public void close() throws Exception {
			body.close();
		}

	}

}
