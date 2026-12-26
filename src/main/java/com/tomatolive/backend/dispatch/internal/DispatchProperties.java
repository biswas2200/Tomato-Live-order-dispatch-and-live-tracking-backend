package com.tomatolive.backend.dispatch.internal;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * The limits of dispatch.
 *
 * @param offerWindow       how long a rider may think about an offer
 * @param riderOfflineAfter a rider silent for this long gets no offers
 * @param firstRadiusMetres where the search for a rider starts
 * @param radiusStepMetres  how much wider each new search is
 * @param maxRadiusMetres   the widest search
 * @param retryAfter        the wait between two searches that found nobody
 * @param giveUpAfter       how long after READY an order without a rider is cancelled
 * @param workers           how many orders are dispatched at the same time
 */
@ConfigurationProperties("dispatch")
record DispatchProperties(
		@DefaultValue("30s") Duration offerWindow,
		@DefaultValue("60s") Duration riderOfflineAfter,
		@DefaultValue("5000") int firstRadiusMetres,
		@DefaultValue("2500") int radiusStepMetres,
		@DefaultValue("15000") int maxRadiusMetres,
		@DefaultValue("10s") Duration retryAfter,
		@DefaultValue("5m") Duration giveUpAfter,
		@DefaultValue("4") int workers,
		@DefaultValue Batching batching) {

	/**
	 * Two orders on one trip.
	 *
	 * @param maxExtraMetres how much longer the way of the second customer may get
	 */
	record Batching(@DefaultValue("true") boolean enabled, @DefaultValue("1000") int maxExtraMetres) {
	}

}
