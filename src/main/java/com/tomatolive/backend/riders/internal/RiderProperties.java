package com.tomatolive.backend.riders.internal;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** @param defaultCapacity how many orders a newly signed-up rider may carry */
@ConfigurationProperties("riders")
record RiderProperties(@DefaultValue("2") int defaultCapacity) {
}
