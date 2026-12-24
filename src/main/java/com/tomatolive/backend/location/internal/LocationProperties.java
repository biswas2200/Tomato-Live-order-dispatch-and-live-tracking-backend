package com.tomatolive.backend.location.internal;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * @param maxPingAge   older pings are refused
 * @param maxClockLead how far a phone's clock may run ahead of ours
 */
@ConfigurationProperties("location")
record LocationProperties(@DefaultValue("60s") Duration maxPingAge, @DefaultValue("5s") Duration maxClockLead) {
}
