package com.tomatolive.backend.support;

import java.util.List;

/** Answers a customer's question from facts about one order, and from nothing else. */
public interface SupportAnswerer {

	/**
	 * @param answeredBy "model" or "template"
	 * @param toolsUsed  the tools with which the model looked up the order, empty for a template
	 */
	record Reply(String text, String answeredBy, List<String> toolsUsed) {
	}

	/** @param facts null when the person has no order */
	Reply answer(String question, OrderFacts facts);

}
