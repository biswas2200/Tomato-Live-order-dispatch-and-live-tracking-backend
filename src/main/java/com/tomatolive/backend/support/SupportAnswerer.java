package com.tomatolive.backend.support;

import java.util.List;

/** Answers a customer's question from facts about one order, and from nothing else. */
public interface SupportAnswerer {

	/**
	 * @param answeredBy "model" or "template"
	 * @param toolsUsed  the tools with which the model looked up the order, empty for a template
	 * @param cached     true when an earlier or simultaneous answer was used, so this question cost no call
	 */
	record Reply(String text, String answeredBy, List<String> toolsUsed, boolean cached) {
	}

	/**
	 * @param person who asks, only to count their questions. It is not part of the answer
	 * @param facts  null when the person has no order
	 */
	Reply answer(String person, String question, OrderFacts facts);

}
