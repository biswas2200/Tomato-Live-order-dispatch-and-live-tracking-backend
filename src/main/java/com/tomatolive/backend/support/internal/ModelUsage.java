package com.tomatolive.backend.support.internal;

import java.util.concurrent.atomic.LongAdder;

/** Counts since the start of the application. It shows what the model costs and what is saved. */
class ModelUsage {

	/** Questions that reached the model. */
	final LongAdder asked = new LongAdder();
	/** Questions answered by an earlier or simultaneous answer. */
	final LongAdder remembered = new LongAdder();
	/** Questions kept from the model by the limit per person. */
	final LongAdder limited = new LongAdder();
	/** Answers that did not agree with the facts. */
	final LongAdder refused = new LongAdder();
	final LongAdder failed = new LongAdder();
	/** Calls to the provider. One question normally needs two. */
	final LongAdder calls = new LongAdder();
	final LongAdder inputTokens = new LongAdder();
	final LongAdder outputTokens = new LongAdder();

	@Override
	public String toString() {
		return "asked=" + asked + " remembered=" + remembered + " limited=" + limited + " refused=" + refused
				+ " failed=" + failed + " calls=" + calls + " input_tokens=" + inputTokens + " output_tokens="
				+ outputTokens;
	}

}
