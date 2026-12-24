package com.tomatolive.backend.location.internal;

import com.tomatolive.backend.location.LocationBuffer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Saves waiting pings twice a second. */
@Slf4j
@Component
@ConditionalOnProperty(name = "background.enabled", matchIfMissing = true)
@RequiredArgsConstructor
class FlushSchedule {

	private final LocationBuffer buffer;

	@Scheduled(fixedDelayString = "${location.flush-interval:500ms}")
	void flush() {
		try {
			buffer.flush();
		}
		catch (RuntimeException e) {
			log.warn("Saving rider positions failed. They stay in memory for the next try.", e);
		}
	}

}
