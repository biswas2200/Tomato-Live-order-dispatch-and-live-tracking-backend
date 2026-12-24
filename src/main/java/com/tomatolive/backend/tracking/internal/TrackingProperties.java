package com.tomatolive.backend.tracking.internal;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * @param roadFactor      how much longer roads are than a straight line
 * @param defaultSpeedMps used until a rider's own speed is known (6 m/s is about 22 km/h)
 * @param minimumSpeedMps used for a rider who stands still, so the estimate stays finite
 * @param heartbeat       how often a quiet stream sends a sign of life
 * @param longestStream   after this the client must connect again
 */
@ConfigurationProperties("tracking")
record TrackingProperties(@DefaultValue("1.4") double roadFactor, @DefaultValue("6") double defaultSpeedMps,
		@DefaultValue("2") double minimumSpeedMps, @DefaultValue("15s") Duration heartbeat,
		@DefaultValue("1h") Duration longestStream) {
}
