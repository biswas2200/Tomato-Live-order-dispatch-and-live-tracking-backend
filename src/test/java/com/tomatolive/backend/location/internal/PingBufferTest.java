package com.tomatolive.backend.location.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tomatolive.backend.location.Ping;
import com.tomatolive.backend.location.RiderPosition;
import com.tomatolive.backend.shared.GeoPoint;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** The buffer alone, writing to a list instead of the database. */
class PingBufferTest {

	private static final Instant START = Instant.parse("2026-01-01T10:00:00Z");

	private final List<List<Ping>> batches = new ArrayList<>();
	private boolean databaseIsDown;
	private final PingBuffer buffer = new PingBuffer(this::write, event -> { });

	@Test
	void manyPingsBecomeOneBatchWithTheNewestPerRider() {
		List<UUID> riders = IntStream.range(0, 50).mapToObj(i -> UUID.randomUUID()).toList();
		riders.forEach(rider -> buffer.add(ping(rider, 1)));
		riders.forEach(rider -> buffer.add(ping(rider, 2)));

		buffer.flush();

		assertThat(batches).hasSize(1);
		assertThat(batches.getFirst()).hasSize(50).allMatch(ping -> ping.recordedAt().equals(START.plusSeconds(2)));
		assertThat(batches.getFirst()).extracting(ping -> ping.riderId().toString()).isSorted();
	}

	@Test
	void aLatePingDoesNotReplaceANewerOne() {
		UUID rider = UUID.randomUUID();
		buffer.add(ping(rider, 5));
		buffer.add(ping(rider, 3));
		buffer.flush();
		assertThat(batches.getFirst()).containsExactly(ping(rider, 5));
	}

	@Test
	void anEmptyBufferWritesNothing() {
		buffer.flush();
		assertThat(batches).isEmpty();
	}

	@Test
	void aFailedFlushKeepsItsPingsForTheNextOne() {
		UUID still = UUID.randomUUID();
		UUID moving = UUID.randomUUID();
		buffer.add(ping(still, 1));
		buffer.add(ping(moving, 1));
		databaseIsDown = true;
		assertThatThrownBy(buffer::flush).isInstanceOf(IllegalStateException.class);
		databaseIsDown = false;
		buffer.add(ping(moving, 2));

		buffer.flush();

		assertThat(batches.getFirst()).containsExactlyInAnyOrder(ping(still, 1), ping(moving, 2));
	}

	private static Ping ping(UUID rider, int second) {
		return new Ping(rider, new GeoPoint(12.9, 77.5), START.plusSeconds(second));
	}

	private List<RiderPosition> write(Collection<Ping> pings) {
		if (databaseIsDown) {
			throw new IllegalStateException("database is down");
		}
		batches.add(List.copyOf(pings));
		return List.of();
	}

}
