package com.tomatolive.backend.dispatch.internal;

import com.tomatolive.backend.dispatch.internal.DispatchEvents.OfferOpened;
import com.tomatolive.backend.location.LocationBuffer;
import com.tomatolive.backend.orders.OrderCancellation;
import com.tomatolive.backend.orders.UnassignedOrders;
import com.tomatolive.backend.orders.UnassignedOrders.UnassignedOrder;
import com.tomatolive.backend.outlets.OutletDirectory;
import com.tomatolive.backend.outlets.OutletView;
import com.tomatolive.backend.riders.RiderCapacity;
import com.tomatolive.backend.riders.RiderCapacity.LockedRider;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Takes one order from the queue and offers it to one rider. Rows are always
 * locked in the same sequence (order, then offer, then rider), here and in the
 * accept and cancel paths, so they cannot deadlock.
 */
@Component
@RequiredArgsConstructor
class DispatchWorker {

	private static final String NO_RIDER = "no rider available";

	private final DispatchJobRepository jobs;
	private final OfferRepository offers;
	private final CandidateFinder candidates;
	private final TripFinder trips;
	private final UnassignedOrders orders;
	private final OrderCancellation cancellation;
	private final OutletDirectory outlets;
	private final RiderCapacity capacity;
	private final LocationBuffer locations;
	private final DispatchProperties properties;
	private final TransactionTemplate transaction;
	private final ApplicationEventPublisher events;

	/** Handles one due job. Returns false when there was none. */
	boolean runOnce() {
		if (!jobs.isAnyDue()) {
			return false;
		}
		// Pings received before the order became ready must count, even if still in memory.
		locations.flush();
		return Boolean.TRUE.equals(transaction.execute(this::handleNextJob));
	}

	/** True when an order still waits for a rider, now or at its next try. */
	boolean hasWaitingJobs() {
		return jobs.isAnyPending();
	}

	private boolean handleNextJob(TransactionStatus status) {
		Optional<DispatchJob> claimed = jobs.claimNext();
		if (claimed.isEmpty()) {
			return false;
		}
		DispatchJob job = claimed.get();
		Optional<UnassignedOrder> order = orders.lock(job.getOrderId());
		if (order.isEmpty() || offers.hasLive(job.getOrderId())) {
			jobs.finish(job.getId());
			return true;
		}
		OutletView outlet = outlets.get(order.get().outletId());
		List<UUID> riders = candidates.find(job.getOrderId(), outlet.fleetId(), outlet.location(),
				job.getRadiusMetres(), trips.ridersGoingTheSameWay(order.get(), outlet.location()));
		if (riders.isEmpty()) {
			retryOrGiveUp(job, order.get());
			return true;
		}
		LockedRider rider = capacity.lockFirst(riders);
		if (rider.freePlaces() > offers.countLive(rider.id())) {
			offers.open(UUID.randomUUID(), job.getOrderId(), rider.id(), properties.offerWindow().toMillis() / 1000.0);
			jobs.finish(job.getId());
			events.publishEvent(new OfferOpened());
		}
		else {
			// Another worker used this rider's last place first. Undo, and search again.
			status.setRollbackOnly();
		}
		return true;
	}

	private void retryOrGiveUp(DispatchJob job, UnassignedOrder order) {
		if (order.waiting().compareTo(properties.giveUpAfter()) >= 0) {
			cancellation.cancelUnfulfilled(order.id(), NO_RIDER);
			jobs.finish(job.getId());
			return;
		}
		int wider = Math.min(job.getRadiusMetres() + properties.radiusStepMetres(), properties.maxRadiusMetres());
		jobs.retryLater(job.getId(), wider, properties.retryAfter().toMillis() / 1000.0);
	}

}
