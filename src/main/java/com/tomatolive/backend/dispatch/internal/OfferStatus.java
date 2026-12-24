package com.tomatolive.backend.dispatch.internal;

/** What became of an offer. WITHDRAWN means the order was cancelled while the offer was open. */
enum OfferStatus {
	OFFERED, ACCEPTED, DECLINED, EXPIRED, WITHDRAWN
}
