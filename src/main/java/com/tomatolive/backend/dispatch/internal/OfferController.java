package com.tomatolive.backend.dispatch.internal;

import com.tomatolive.backend.shared.ApiException;
import com.tomatolive.backend.shared.ApiGroups;
import com.tomatolive.backend.shared.CurrentUser;
import com.tomatolive.backend.shared.Refusals;
import io.swagger.v3.oas.annotations.Operation;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Lets a rider see and answer their own offers. */
@RestController
@RequestMapping("/api/riders/{id}/offers")
@PreAuthorize("hasRole('RIDER')")
@RequiredArgsConstructor
class OfferController {

	private final OfferService offers;

	/** The field names are fixed by the brief. */
	record OfferSummary(UUID offerId, UUID orderId) {
	}

	record OfferList(List<OfferSummary> offers) {
	}

	record OfferAnswer(UUID offerId, UUID orderId, OfferStatus status) {

		static OfferAnswer of(Offer offer) {
			return new OfferAnswer(offer.getId(), offer.getOrderId(), offer.getStatus());
		}

	}

	@Operation(operationId = "listOffers", summary = "See the open offers", tags = ApiGroups.RIDER, description = """
			Empty when nothing is offered at the moment. An offer disappears after 30 seconds, and then the next rider is asked.""")
	@GetMapping
	OfferList list(CurrentUser user, @PathVariable UUID id) {
		requireSelf(user, id);
		return new OfferList(offers.liveOffers(id).stream()
				.map(offer -> new OfferSummary(offer.getId(), offer.getOrderId())).toList());
	}

	@Operation(operationId = "acceptOffer", summary = "Accept an offer", tags = ApiGroups.RIDER, description = """
			The order now belongs to this rider. Accepting the same offer twice is safe.""")
	@Refusals({
			"404 OFFER_NOT_FOUND: you have no such offer",
			"409 OFFER_EXPIRED: the 30 seconds are over",
			"409 OFFER_CLOSED: the offer was already answered or withdrawn",
			"409 RIDER_FULL: the rider carries as many orders as they can" })
	@PostMapping("/{offerId}/accept")
	OfferAnswer accept(CurrentUser user, @PathVariable UUID id, @PathVariable UUID offerId) {
		requireSelf(user, id);
		return OfferAnswer.of(offers.accept(id, offerId));
	}

	@Operation(operationId = "declineOffer", summary = "Decline an offer", tags = ApiGroups.RIDER, description = """
			The next rider is asked at once. This rider is not asked again for the same order.""")
	@Refusals({
			"404 OFFER_NOT_FOUND: you have no such offer",
			"409 OFFER_EXPIRED: the 30 seconds are over",
			"409 OFFER_CLOSED: the offer was already answered or withdrawn" })
	@PostMapping("/{offerId}/decline")
	OfferAnswer decline(CurrentUser user, @PathVariable UUID id, @PathVariable UUID offerId) {
		requireSelf(user, id);
		return OfferAnswer.of(offers.decline(id, offerId));
	}

	private static void requireSelf(CurrentUser user, UUID riderId) {
		if (!user.id().equals(riderId)) {
			throw ApiException.forbidden("You can only use your own offers.");
		}
	}

}
