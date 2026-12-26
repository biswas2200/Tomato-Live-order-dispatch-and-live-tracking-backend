package com.tomatolive.backend.dispatch.internal;

import com.tomatolive.backend.dispatch.OfferHistory;
import com.tomatolive.backend.orders.OrderAssignment;
import com.tomatolive.backend.orders.OrderEvents.OrderClosed;
import com.tomatolive.backend.riders.RiderCapacity;
import com.tomatolive.backend.shared.ApiException;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** A rider's answers to offers. */
@Service
@RequiredArgsConstructor
@Transactional
class OfferService implements OfferHistory {

	private final OfferRepository offers;
	private final OrderAssignment orders;
	private final RiderCapacity capacity;
	private final TripFinder trips;
	private final DispatchQueue queue;

	/** Offers the rider can still accept, oldest first. */
	@Transactional(readOnly = true)
	public List<Offer> liveOffers(UUID riderId) {
		return offers.findLive(riderId);
	}

	/**
	 * Gives the order to the rider. Three conditional updates must all succeed:
	 * the order has no rider, the offer is open and in time, and the rider has
	 * room. If one fails, all are undone. Accepting again after success answers
	 * the same, so a rider whose connection dropped can safely repeat the call.
	 */
	public Offer accept(UUID riderId, UUID offerId) {
		Offer offer = find(riderId, offerId);
		if (offer.getStatus() == OfferStatus.ACCEPTED) {
			return offer;
		}
		if (!orders.assign(offer.getOrderId(), riderId)) {
			Offer now = find(riderId, offerId);
			if (now.getStatus() == OfferStatus.ACCEPTED) {
				return now;
			}
			throw tooLate(now);
		}
		// Locks the other order, so it comes before the offer and the rider. See SharedTrips.
		trips.joinTrip(offer.getOrderId(), riderId);
		if (offers.answer(offerId, OfferStatus.ACCEPTED.name()) == 0) {
			throw tooLate(find(riderId, offerId));
		}
		if (!capacity.claim(riderId)) {
			throw ApiException.conflict("RIDER_FULL", "You already carry as many orders as you can.");
		}
		return find(riderId, offerId);
	}

	/** Turns the offer down, and sends the order to the next rider at once. */
	public Offer decline(UUID riderId, UUID offerId) {
		Offer offer = find(riderId, offerId);
		if (offer.getStatus() == OfferStatus.DECLINED) {
			return offer;
		}
		if (offers.answer(offerId, OfferStatus.DECLINED.name()) == 0) {
			throw tooLate(find(riderId, offerId));
		}
		queue.add(offer.getOrderId());
		return find(riderId, offerId);
	}

	@Override
	@Transactional(readOnly = true)
	public int countMissed(UUID orderId) {
		return offers.countMissed(orderId);
	}

	/** Closes the open offer of an order that was cancelled, in the same transaction. */
	@EventListener
	public void on(OrderClosed event) {
		offers.withdraw(event.orderId());
	}

	private Offer find(UUID riderId, UUID offerId) {
		return offers.findById(offerId).filter(offer -> offer.getRiderId().equals(riderId))
				.orElseThrow(() -> ApiException.notFound("OFFER_NOT_FOUND", "You have no such offer."));
	}

	private static ApiException tooLate(Offer offer) {
		return switch (offer.getStatus()) {
			case OFFERED, EXPIRED -> ApiException.conflict("OFFER_EXPIRED", "The time to answer this offer is over.");
			case ACCEPTED, DECLINED, WITHDRAWN -> ApiException.conflict("OFFER_CLOSED", "This offer is closed.");
		};
	}

}
