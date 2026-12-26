package com.tomatolive.backend.tracking.internal;

import com.tomatolive.backend.orders.OrderView;
import com.tomatolive.backend.shared.GeoPoint;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.locks.ReentrantLock;

/** An order somebody is watching, with its last known state and all its open streams. */
class TrackedOrder {

	/** Held while reading the state and queueing it, so an older state never follows a newer one. */
	final ReentrantLock lock = new ReentrantLock();
	final List<Subscriber> subscribers = new CopyOnWriteArrayList<>();
	volatile OrderView order;
	volatile GeoPoint outlet;
	/** The customer served first on the same trip, or null. */
	volatile OrderView stopBefore;

}
