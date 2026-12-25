package com.tomatolive.backend.support.internal;

import com.tomatolive.backend.delays.DelayLabel;
import com.tomatolive.backend.orders.OrderView;
import com.tomatolive.backend.orders.PaymentStatus;
import com.tomatolive.backend.support.OrderFacts;
import com.tomatolive.backend.support.SupportAnswerer;
import java.time.Duration;
import java.util.List;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/** Recognises two kinds of question by their words and fills fixed sentences with facts. */
@Component
class TemplateAnswerer implements SupportAnswerer {

	private static final Pattern LATE = Pattern.compile("\\b(late|delay(ed|s)?|slow|so long|taking|waiting)\\b"
			+ "|\\b((has|have|had|is|was|did|does)n['\u2019]?t|not)\\b.{0,60}\\b(come|arrived?|here|delivered|received?|got|picked up)\\b",
			Pattern.CASE_INSENSITIVE);
	private static final Pattern WHERE = Pattern.compile("\\b(where|when|status|track|eta|arriv(e|es|ing)|how long)\\b"
			+ "|\\b(has|have|is|was|did|will)\\s+(my|the|it)\\b.{0,60}\\b(come|coming|arrived?|here|delivered|ready|picked up|on (its|the) way)\\b",
			Pattern.CASE_INSENSITIVE);

	@Override
	public Reply answer(String person, String question, OrderFacts facts) {
		boolean late = LATE.matcher(question).find();
		if (!late && !WHERE.matcher(question).find()) {
			return reply("I can only help with order status and delays.");
		}
		if (facts == null) {
			return reply("You have no orders yet.");
		}
		String status = status(facts.order()) + arrival(facts.eta());
		return reply(late ? reason(facts.delay()) + " " + status : status);
	}

	private static Reply reply(String text) {
		return new Reply(text, "template", List.of(), false);
	}

	static String status(OrderView order) {
		return switch (order.status()) {
			case PLACED -> order.paymentStatus() == PaymentStatus.PAID
					? "Your order is placed and is waiting for the outlet to accept it."
					: "Your order is placed and is waiting for your payment.";
			case ACCEPTED -> "Your order is being prepared.";
			case READY -> order.riderId() == null ? "Your food is ready and we are looking for a rider."
					: "Your food is ready and a rider is on the way to the outlet.";
			case PICKED_UP -> "Your rider has the food and is on the way to you.";
			case DELIVERED -> "Your order was delivered.";
			case CANCELLED -> "Your order was cancelled.";
		};
	}

	private static String arrival(Duration eta) {
		if (eta == null) {
			return "";
		}
		long minutes = minutes(eta);
		return " It should arrive in about " + minutes + (minutes == 1 ? " minute." : " minutes.");
	}

	/** Whole minutes, rounded up. */
	static long minutes(Duration eta) {
		return Math.max(1, eta.plusSeconds(59).toMinutes());
	}

	static String reason(DelayLabel delay) {
		return switch (delay) {
			case null -> "There is no delay recorded for this order.";
			case NO_RIDER_AVAILABLE -> "It is late because several riders could not take the order.";
			case PICKUP_DELAY -> "It is late because the food waited more than 20 minutes for pickup.";
		};
	}

}
