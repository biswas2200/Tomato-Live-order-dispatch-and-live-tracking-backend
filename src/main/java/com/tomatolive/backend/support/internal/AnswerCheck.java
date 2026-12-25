package com.tomatolive.backend.support.internal;

import com.tomatolive.backend.orders.OrderStatus;
import com.tomatolive.backend.orders.PaymentStatus;
import com.tomatolive.backend.support.OrderFacts;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Compares a model's answer with the facts it was given. It is strict on purpose:
 * a good answer that is refused costs nothing, because a fixed sentence replaces it.
 */
final class AnswerCheck {

	private static final Pattern NUMBER = Pattern.compile("\\d+");
	/** Reasons we have no data about. */
	private static final Pattern GUESS = pattern("traffic|weather|rain|accident|breakdown|busy");
	private static final Pattern NEGATED = pattern("(not|n['’]t|never)\\s+(yet\\s+)?(been\\s+)?$");
	private static final Pattern FUTURE = pattern("\\b(will|to|should|can|gets?)\\s+(be\\s+)?$");

	private static final List<Claim> CLAIMS = List.of(
			new Claim("delivered", true, facts -> facts.order().status() == OrderStatus.DELIVERED),
			new Claim("cancell?ed", false, facts -> facts.order().status() == OrderStatus.CANCELLED),
			new Claim("picked up", true, facts -> hasLeftTheOutlet(facts.order().status())),
			new Claim("on (its|the|their|his|her) way to you", false,
					facts -> facts.order().status() == OrderStatus.PICKED_UP),
			new Claim("refund(ed)?", false, facts -> facts.order().paymentStatus() == PaymentStatus.REFUND_PENDING));

	private AnswerCheck() {
	}

	/** True when every state, number and reason in the text agrees with the facts. */
	static boolean agrees(String text, OrderFacts facts, String toolResults) {
		return !GUESS.matcher(text).find() && numbers(toolResults).containsAll(numbers(text))
				&& CLAIMS.stream().allMatch(claim -> claim.holds(text, facts));
	}

	private static boolean hasLeftTheOutlet(OrderStatus status) {
		return status == OrderStatus.PICKED_UP || status == OrderStatus.DELIVERED;
	}

	private static Set<String> numbers(String text) {
		Set<String> found = new HashSet<>();
		Matcher matcher = NUMBER.matcher(text);
		while (matcher.find()) {
			found.add(matcher.group());
		}
		return found;
	}

	private static Pattern pattern(String regex) {
		return Pattern.compile(regex, Pattern.CASE_INSENSITIVE);
	}

	/** Words that are only right in some states. With "not" in front they are only right in the others. */
	private record Claim(Pattern words, boolean mayBeFuture, Predicate<OrderFacts> isTrue) {

		Claim(String words, boolean mayBeFuture, Predicate<OrderFacts> isTrue) {
			this(pattern("\\b(" + words + ")\\b"), mayBeFuture, isTrue);
		}

		boolean holds(String text, OrderFacts facts) {
			boolean truth = facts != null && isTrue.test(facts);
			Matcher matcher = words.matcher(text);
			while (matcher.find()) {
				String before = text.substring(0, matcher.start());
				if (mayBeFuture && !truth && FUTURE.matcher(before).find()) {
					continue;
				}
				if (NEGATED.matcher(before).find() == truth) {
					return false;
				}
			}
			return true;
		}

	}

}
