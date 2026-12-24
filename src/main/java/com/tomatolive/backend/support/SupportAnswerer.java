package com.tomatolive.backend.support;

/**
 * Answers a customer's question from facts about one order. Today this is done
 * with fixed sentences. A language model can implement it later, with the same
 * facts, so it cannot invent a status either.
 */
public interface SupportAnswerer {

	/** @param facts null when the person has no order */
	String answer(String question, OrderFacts facts);

}
