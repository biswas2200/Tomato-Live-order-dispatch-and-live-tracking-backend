package com.tomatolive.backend.delays.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.tomatolive.backend.IntegrationTest;
import com.tomatolive.backend.delays.DelayLabel;
import com.tomatolive.backend.delays.DelayReasons;
import com.tomatolive.backend.orders.OrderLookup;
import com.tomatolive.backend.shared.CurrentUser;
import com.tomatolive.backend.shared.Role;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Delay labels from the real history of an order. */
class DelayClassifierTest extends IntegrationTest {

	@Autowired
	DelayReasons reasons;

	@Autowired
	OrderLookup orders;

	private UUID outlet;
	private CurrentUser patrick;
	private UUID order;

	@BeforeEach
	void anAssignedOrder() {
		outlet = insertOutlet();
		patrick = insertRider(outlet, 2);
		order = insertOrder(outlet, insertUser(Role.CUSTOMER, null), "READY", patrick);
	}

	@Test
	void waitingOverTwentyMinutesForPickupIsAPickupDelay() {
		readyMinutesAgo(19);
		assertThat(reason()).isEmpty();
		readyMinutesAgo(21);
		assertThat(reason()).contains(DelayLabel.PICKUP_DELAY);
	}

	@Test
	void afterPickupOnlyTheTimeUntilPickupCounts() {
		jdbc.sql("""
				UPDATE orders SET status = 'PICKED_UP', ready_at = now() - interval '60 minutes',
				picked_up_at = now() - interval '45 minutes'
				""").update();
		assertThat(reason()).isEmpty();
	}

	@Test
	void threeMissedOffersMeanNoRiderWasAvailable() {
		insertOffer(order, insertRider(outlet, 2), "EXPIRED", -1);
		insertOffer(order, insertRider(outlet, 2), "DECLINED", -1);
		insertOffer(order, insertRider(outlet, 2), "WITHDRAWN", -1);
		assertThat(reason()).isEmpty();
		insertOffer(order, insertRider(outlet, 2), "EXPIRED", -1);
		readyMinutesAgo(30);
		assertThat(reason()).as("the cause comes before its effect").contains(DelayLabel.NO_RIDER_AVAILABLE);
	}

	@Test
	void theLabelIsSavedOnTheOrderAtPickup() throws Exception {
		readyMinutesAgo(25);
		moveOrder(patrick, order, "PICKED_UP").andExpect(status().isOk());
		getAs(insertUser(Role.ADMIN, null), "/api/orders/" + order)
				.andExpect(jsonPath("$.delay_label").value("PICKUP_DELAY"));
	}

	private void readyMinutesAgo(int minutes) {
		jdbc.sql("UPDATE orders SET ready_at = now() - make_interval(mins => ?)").param(minutes).update();
	}

	private Optional<DelayLabel> reason() {
		return reasons.of(orders.find(order).orElseThrow());
	}

}
