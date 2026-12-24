package com.tomatolive.backend.location.internal;

import com.tomatolive.backend.location.LocationBuffer;
import com.tomatolive.backend.location.Ping;
import com.tomatolive.backend.location.PositionsUpdated;
import com.tomatolive.backend.location.RiderPosition;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.locks.ReentrantLock;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

/** Holds the newest ping of each rider and writes them as one batch. */
@Component
@RequiredArgsConstructor
class PingBuffer implements LocationBuffer {

	private final PositionWriter writer;
	private final ApplicationEventPublisher events;
	private final ConcurrentMap<UUID, Ping> waiting = new ConcurrentHashMap<>();
	private final ReentrantLock flushing = new ReentrantLock();

	@Override
	public void add(Ping ping) {
		waiting.merge(ping.riderId(), ping, PingBuffer::newer);
	}

	/** One flush at a time, so a caller also waits for a batch that is already on its way. */
	@Override
	public void flush() {
		flushing.lock();
		try {
			List<Ping> batch = takeAll();
			if (!batch.isEmpty()) {
				List<RiderPosition> saved = writeOrPutBack(batch);
				events.publishEvent(new PositionsUpdated(saved));
			}
		}
		finally {
			flushing.unlock();
		}
	}

	/** Ordered by rider, so two instances lock rows in the same order and cannot deadlock. */
	private List<Ping> takeAll() {
		List<Ping> batch = new ArrayList<>();
		for (UUID rider : waiting.keySet()) {
			Ping ping = waiting.remove(rider);
			if (ping != null) {
				batch.add(ping);
			}
		}
		batch.sort(Comparator.comparing(ping -> ping.riderId().toString()));
		return batch;
	}

	private List<RiderPosition> writeOrPutBack(List<Ping> batch) {
		try {
			return writer.write(batch);
		}
		catch (RuntimeException e) {
			batch.forEach(this::add);
			throw e;
		}
	}

	private static Ping newer(Ping one, Ping other) {
		return other.recordedAt().isBefore(one.recordedAt()) ? one : other;
	}

}
