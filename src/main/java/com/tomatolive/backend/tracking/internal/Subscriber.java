package com.tomatolive.backend.tracking.internal;

import java.io.IOException;
import java.time.Duration;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * One open stream. Messages wait in a small queue and a virtual thread of its own
 * sends them, so a slow phone holds up nobody else. A phone that falls too far
 * behind is disconnected.
 */
@RequiredArgsConstructor
class Subscriber {

	private static final int LONGEST_BACKLOG = 256;

	private final SseEmitter emitter;
	/** Only the customer's own stream may carry the delivery code. */
	private final boolean customer;
	private final Duration heartbeat;
	private final Runnable onClosed;

	private final BlockingQueue<TrackingMessage> waiting = new LinkedBlockingQueue<>(LONGEST_BACKLOG);

	boolean isCustomer() {
		return customer;
	}

	void start() {
		emitter.onCompletion(this::end);
		emitter.onTimeout(this::end);
		emitter.onError(e -> end());
		Thread.ofVirtual().name("tracking-stream").start(this::sendAll);
	}

	/** Queues a message. Never blocks. */
	void send(TrackingMessage message) {
		if (!waiting.offer(message)) {
			waiting.clear();
			waiting.offer(TrackingMessage.END);
		}
	}

	void end() {
		send(TrackingMessage.END);
	}

	private void sendAll() {
		try {
			while (true) {
				TrackingMessage message = waiting.poll(heartbeat.toMillis(), TimeUnit.MILLISECONDS);
				if (message == TrackingMessage.END) {
					emitter.complete();
					return;
				}
				// The regular sign of life is also how a vanished client is noticed.
				emitter.send(message == null ? SseEmitter.event().comment("heartbeat")
						: SseEmitter.event().name(message.name()).data(message.data(), MediaType.APPLICATION_JSON));
			}
		}
		catch (IOException | IllegalStateException e) {
			// The client is gone. The container closes the connection itself.
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
		finally {
			onClosed.run();
		}
	}

}
