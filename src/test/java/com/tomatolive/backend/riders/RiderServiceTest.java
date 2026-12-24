package com.tomatolive.backend.riders;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.tomatolive.backend.IntegrationTest;
import com.tomatolive.backend.shared.CurrentUser;
import com.tomatolive.backend.shared.Role;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Rider approval by the outlet, and the capacity counter. */
class RiderServiceTest extends IntegrationTest {

	private static final String APPROVE = "{\"decision\": \"APPROVED\"}";

	@Autowired
	RiderCapacity capacity;

	private UUID outlet;
	private CurrentUser rider;

	@BeforeEach
	void riderWaitsForApproval() {
		outlet = insertOutlet();
		rider = insertRider(outlet, 2);
		jdbc.sql("UPDATE riders SET approval_status = 'PENDING'").update();
	}

	@Test
	void staffApproveARiderOfTheirOwnOutlet() throws Exception {
		postJson(insertUser(Role.OUTLET_STAFF, outlet), approvalPath(outlet), APPROVE).andExpect(status().isOk())
				.andExpect(jsonPath("$.approval_status").value("APPROVED"));
		assertThat(approval()).isEqualTo("APPROVED");
	}

	@Test
	void staffOfAnotherOutletAreRefused() throws Exception {
		CurrentUser stranger = insertUser(Role.OUTLET_STAFF, insertOutlet());
		postJson(stranger, approvalPath(outlet), APPROVE).andExpect(status().isForbidden());
		postJson(stranger, approvalPath(stranger.outletId()), APPROVE).andExpect(status().isNotFound());
		assertThat(approval()).isEqualTo("PENDING");
	}

	@Test
	void aRiderCannotApproveThemselves() throws Exception {
		postJson(rider, approvalPath(outlet), APPROVE).andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));
	}

	@Test
	void refusesAnUnknownDecisionAndGoingBackToPending() throws Exception {
		CurrentUser staff = insertUser(Role.OUTLET_STAFF, outlet);
		postJson(staff, approvalPath(outlet), "{\"decision\": \"MAYBE\"}").andExpect(status().isBadRequest());
		postJson(staff, approvalPath(outlet), "{\"decision\": \"PENDING\"}").andExpect(status().isBadRequest());
		postJson(staff, approvalPath(outlet), "{}").andExpect(status().isBadRequest());
	}

	@Test
	void capacityIsNeverExceededByParallelClaims() {
		long claimed = IntStream.range(0, 20).parallel().filter(i -> capacity.claim(rider.id())).count();
		assertThat(claimed).isEqualTo(2);
		assertThat(activeCount(rider)).isEqualTo(2);
	}

	@Test
	void releaseFreesOnePlaceAndNeverGoesBelowZero() {
		capacity.claim(rider.id());
		capacity.release(rider.id());
		capacity.release(rider.id());
		assertThat(activeCount(rider)).isZero();
	}

	private String approvalPath(UUID outletId) {
		return "/api/outlets/" + outletId + "/riders/" + rider.id() + "/approval";
	}

	private String approval() {
		return jdbc.sql("SELECT approval_status FROM riders").query(String.class).single();
	}

}
