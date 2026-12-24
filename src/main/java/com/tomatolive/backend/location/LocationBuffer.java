package com.tomatolive.backend.location;

/** Collects pings in memory and saves them together. */
public interface LocationBuffer {

	/** Keeps the ping until the next flush. Only the newest ping of each rider matters. */
	void add(Ping ping);

	/** Saves everything collected so far. When it returns, those positions are visible to queries. */
	void flush();

}
