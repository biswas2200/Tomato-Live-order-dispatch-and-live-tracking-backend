package com.tomatolive.backend.dispatch.internal;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.tomatolive.backend.IntegrationTest;
import com.tomatolive.backend.shared.CurrentUser;
import com.tomatolive.backend.shared.Role;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;

/** The real loops with real time. Offers last 2 seconds here instead of 30. */
@TestPropertySource(properties = { "background.enabled=true", "dispatch.offer-window=2s" })
class DispatchLoopsTest extends IntegrationTest {

	@Autowired
	DispatchLoops loops;

	private UUID outlet;
	private UUID order;

	@BeforeEach
	void twoRidersAndAnOrder() {
		loops.start();
		outlet = insertOutlet();
		for (int metres : List.of(200, 400)) {
			placeRider(insertRider(outlet, 2), metres);
		}
		order = insertOrder(outlet, insertUser(Role.CUSTOMER, null), "ACCEPTED", null);
	}

	@AfterEach
	void stop() {
		loops.stop();
	}

	@Test
	void anUnansweredOfferReachesTheNextRiderWithinASecondOfExpiring() throws Exception {
		makeReady();
		await().atMost(1, SECONDS).until(() -> offers() == 1);
		await().atMost(4, SECONDS).until(() -> offers() == 2);
		assertThat(secondsLate()).isBetween(0.0, 1.0);
	}

	@Test
	void aRestartInTheMiddleOfAnOfferLosesNothing() throws Exception {
		makeReady();
		await().atMost(1, SECONDS).until(() -> offers() == 1);
		loops.stop();
		loops.start();
		await().atMost(4, SECONDS).until(() -> offers() == 2);
		assertThat(secondsLate()).isBetween(0.0, 1.0);
	}

	private void makeReady() throws Exception {
		CurrentUser staff = insertUser(Role.OUTLET_STAFF, outlet);
		moveOrder(staff, order, "READY");
	}

	private long offers() {
		return jdbc.sql("SELECT count(*) FROM offers").query(Long.class).single();
	}

	/** Time between the first offer running out and the second being made. */
	private double secondsLate() {
		return jdbc.sql("""
				SELECT EXTRACT(EPOCH FROM max(created_at) - min(expires_at)) FROM offers
				""").query(Double.class).single();
	}

}
