package com.tomatolive.backend.delays.internal;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * @param pickupLimit  how long ready food may wait before it counts as late
 * @param missedOffers how many unanswered or declined offers mean that no rider was available
 */
@ConfigurationProperties("delays")
record DelayProperties(@DefaultValue("20m") Duration pickupLimit, @DefaultValue("3") int missedOffers) {
}
