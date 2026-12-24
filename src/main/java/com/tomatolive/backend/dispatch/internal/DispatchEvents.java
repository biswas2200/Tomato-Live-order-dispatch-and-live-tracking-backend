package com.tomatolive.backend.dispatch.internal;

/** Signals inside the dispatch module. They wake the background loops after the commit. */
final class DispatchEvents {

	private DispatchEvents() {
	}

	/** An order joined the queue. */
	record JobQueued() {
	}

	/** An offer was made, so there may be an earlier deadline. */
	record OfferOpened() {
	}

}
