package com.tomatolive.backend.dispatch.internal;

import com.tomatolive.backend.shared.ApiException;
import com.tomatolive.backend.shared.CurrentUser;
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

	@GetMapping
	OfferList list(CurrentUser user, @PathVariable UUID id) {
		requireSelf(user, id);
		return new OfferList(offers.liveOffers(id).stream()
				.map(offer -> new OfferSummary(offer.getId(), offer.getOrderId())).toList());
	}

	@PostMapping("/{offerId}/accept")
	OfferAnswer accept(CurrentUser user, @PathVariable UUID id, @PathVariable UUID offerId) {
		requireSelf(user, id);
		return OfferAnswer.of(offers.accept(id, offerId));
	}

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
