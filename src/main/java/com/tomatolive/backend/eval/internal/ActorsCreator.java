package com.tomatolive.backend.eval.internal;

import com.tomatolive.backend.accounts.EvalAccounts;
import com.tomatolive.backend.accounts.TokenIssuer;
import com.tomatolive.backend.eval.internal.ActorsController.Actor;
import com.tomatolive.backend.eval.internal.ActorsController.Actors;
import com.tomatolive.backend.eval.internal.ActorsController.ActorsRequest;
import com.tomatolive.backend.eval.internal.ActorsController.RiderActor;
import com.tomatolive.backend.location.RiderPositions;
import com.tomatolive.backend.outlets.EvalOutlets;
import com.tomatolive.backend.riders.RiderRegistry;
import com.tomatolive.backend.shared.CurrentUser;
import com.tomatolive.backend.shared.Role;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Builds the people for one test. Outlets and riders made together share a fleet. */
@Component
@RequiredArgsConstructor
class ActorsCreator {

	private final EvalOutlets outlets;
	private final EvalAccounts accounts;
	private final RiderRegistry riders;
	private final RiderPositions positions;
	private final TokenIssuer tokens;

	@Transactional
	public Actors create(ActorsRequest request) {
		int capacity = request.riderCapacity();
		List<CurrentUser> riderUsers = List.of();
		List<CurrentUser> staff = List.of();
		if (request.riders() > 0 || request.restaurants() > 0) {
			// A call that makes only one side joins the newest fleet, so the two sides can meet.
			boolean bothSides = request.riders() > 0 && request.restaurants() > 0;
			UUID fleet = bothSides ? outlets.newFleet() : outlets.newestFleet();
			staff = accounts.createStaff(outlets.create(fleet, request.near(), request.restaurants()));
			riderUsers = accounts.create(Role.RIDER, request.riders());
			List<UUID> riderIds = riderUsers.stream().map(CurrentUser::id).toList();
			riders.registerApproved(riderIds, fleet, capacity);
			positions.placeOnline(riderIds, request.near());
		}
		return new Actors(
				riderUsers.stream().map(r -> new RiderActor(r.id(), tokens.issue(r), capacity)).toList(),
				staff.stream().map(s -> new Actor(s.outletId(), tokens.issue(s))).toList(),
				accounts.create(Role.CUSTOMER, request.customers()).stream()
						.map(c -> new Actor(c.id(), tokens.issue(c))).toList());
	}

}
