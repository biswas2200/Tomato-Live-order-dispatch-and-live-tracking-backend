package com.tomatolive.backend.shared;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Turns on timed background work. */
@Configuration
@EnableScheduling
class SchedulingConfig {
}
