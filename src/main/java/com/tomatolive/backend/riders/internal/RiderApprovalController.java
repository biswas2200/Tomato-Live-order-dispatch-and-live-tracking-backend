package com.tomatolive.backend.riders.internal;

import com.tomatolive.backend.riders.ApprovalStatus;
import com.tomatolive.backend.shared.ApiException;
import com.tomatolive.backend.shared.ApiGroups;
import com.tomatolive.backend.shared.CurrentUser;
import com.tomatolive.backend.shared.Refusals;
import com.tomatolive.backend.shared.Role;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** Lets an outlet approve or reject its riders. */
@RestController
@RequiredArgsConstructor
class RiderApprovalController {

	private final RiderService riders;

	record ApprovalRequest(@NotNull ApprovalStatus decision) {
	}

	record ApprovalResult(UUID riderId, ApprovalStatus approvalStatus) {
	}

	@Operation(operationId = "approveRider", summary = "Approve or reject a rider", tags = ApiGroups.TOKEN, description = """
			Only approved riders get offers. Restaurant staff decide about their own riders only. The demo rider and test riders are approved already.""")
	@Refusals({
			"404 RIDER_NOT_FOUND: this restaurant has no such rider" })
	@io.swagger.v3.oas.annotations.parameters.RequestBody(content = @Content(examples = {
			@ExampleObject(name = "Approve", value = """
			{ "decision": "APPROVED" }"""),
			@ExampleObject(name = "Reject", value = """
			{ "decision": "REJECTED" }""") }))
	@PostMapping("/api/outlets/{outletId}/riders/{riderId}/approval")
	@PreAuthorize("hasAnyRole('OUTLET_STAFF', 'ADMIN')")
	ApprovalResult decide(CurrentUser user, @PathVariable UUID outletId, @PathVariable UUID riderId,
			@Valid @RequestBody ApprovalRequest request) {
		if (user.role() != Role.ADMIN && !user.staffOf(outletId)) {
			throw ApiException.forbidden("You can only act for your own outlet.");
		}
		riders.decide(outletId, riderId, request.decision());
		return new ApprovalResult(riderId, request.decision());
	}

}
