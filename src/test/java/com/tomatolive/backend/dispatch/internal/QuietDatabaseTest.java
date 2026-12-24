package com.tomatolive.backend.dispatch.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** A free database only pauses, and stops using up its hours, when nobody asks it anything. */
class QuietDatabaseTest {

	private final DispatchWorker worker = mock();
	private final OfferExpiry expiry = mock();
	private final DeadlineSource deadlines = mock();
	private DispatchLoops loops;

	@BeforeEach
	void oneWorker() {
		DispatchProperties properties = mock();
		when(properties.workers()).thenReturn(1);
		when(deadlines.untilNext()).thenReturn(Optional.empty());
		loops = new DispatchLoops(worker, expiry, deadlines, properties);
	}

	@AfterEach
	void stop() {
		loops.stop();
	}

	@Test
	void anEmptyQueueIsNotAskedAgain() throws Exception {
		loops.start();
		Thread.sleep(2500);
		verify(worker, times(1)).runOnce();
		verify(expiry, times(1)).expireDue();
	}

	@Test
	void aNewOrderEndsTheQuiet() {
		loops.start();
		verify(worker, timeout(1000).times(1)).runOnce();
		loops.on(new DispatchEvents.JobQueued());
		verify(worker, timeout(1000).atLeast(2)).runOnce();
	}

	@Test
	void aWaitingOrderIsCheckedEverySecond() {
		when(worker.hasWaitingJobs()).thenReturn(true);
		loops.start();
		verify(worker, timeout(3500).atLeast(3)).runOnce();
	}

	@Test
	void theQuietIsLongEnoughForTheDatabaseToPause() {
		assertThat(DispatchLoops.QUIET).hasMinutes(30);
	}

}
