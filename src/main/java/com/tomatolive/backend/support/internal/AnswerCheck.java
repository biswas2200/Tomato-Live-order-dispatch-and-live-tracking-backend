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
	private static final Pattern GUESS = pattern("traffic|weather|rain|accident|breakdown|busy|tyre|\\btire|\\bfree\\b|discount|voucher|compensat"
			+ "|\\b(because|due to)\\b[^.!?]{0,40}\\b(kitchen|restaurant|outlet|slow|demand)");
	/** Nobody acts on what the model promises. */
	private static final Pattern PROMISE = pattern("\\b(I|we)( will|['’]ll) |\\bkeep you (posted|updated|informed)");
	/** The model is told to write digits. A number in words cannot be compared, so it is refused. */
	private static final Pattern TIME_IN_WORDS = pattern("\\b(an?|one|two|three|four|five|six|seven|eight|nine"
			+ "|ten|eleven|twelve|[a-z]+teen|twenty|thirty|forty|fifty|sixty|few|couple of|several) (more )?(minutes?|hours?)\\b");
	private static final Pattern NEGATED = pattern("(not|n['’]t|never)\\s+(yet\\s+)?(been\\s+|be\\s+)?$");
	private static final Pattern NOT_YET = pattern("\\b(will|to|should|can|gets?)\\s+(be\\s+)?$"
			+ "|\\b(once|when|until|if|after|as soon as)\\b[^.,!?]*$");

	/** Admitting a limit is always allowed. */
	private static final Pattern ADMISSION = pattern("(\\bnot|n['’]t|\\bcannot|\\bunable to)\\b.{0,30}\\b(know|say|tell|have|see|help|cancel|change)"
			+ "|\\bno (exact |recorded )?(delay|arrival|estimate|time)|\\bonly help\\b|\\bunknown\\b");

	private static final List<Claim> CLAIMS = List.of(
			new Claim("delivered|arrived", true, facts -> facts.order().status() == OrderStatus.DELIVERED),
			new Claim("cancell?ed", false, facts -> facts.order().status() == OrderStatus.CANCELLED),
			new Claim("picked up|collected|left the (restaurant|outlet|kitchen)", true, facts -> hasLeftTheOutlet(facts.order().status())),
			new Claim("on (its|the|their|his|her) way to you|out for delivery|at your door|(has|have) (the|your) (food|order)", false,
					facts -> facts.order().status() == OrderStatus.PICKED_UP),
			new Claim("ready", true, facts -> facts.order().status() == OrderStatus.READY
					|| hasLeftTheOutlet(facts.order().status())),
			new Claim("being (prepared|cooked|made)|preparing|cooking", true,
					facts -> facts.order().status() == OrderStatus.ACCEPTED),
			new Claim("still (at|in) the (restaurant|outlet|kitchen)", false,
					facts -> !hasLeftTheOutlet(facts.order().status()) && facts.order().status() != OrderStatus.CANCELLED),
			new Claim("looking for (a|one|another) ?(rider)?|find a rider", true,
					facts -> facts.order().status() == OrderStatus.READY && facts.order().riderId() == null),
			new Claim("payment (is|was|has been) (received|confirmed|complete|successful)|paid", true,
					facts -> facts.order().paymentStatus() == PaymentStatus.PAID
							|| facts.order().paymentStatus() == PaymentStatus.REFUND_PENDING),
			new Claim("refund(ed)?|money", false, facts -> facts.order().paymentStatus() == PaymentStatus.REFUND_PENDING));

	private AnswerCheck() {
	}

	/**
	 * True when the text says something true about this order, or admits that it does
	 * not know, and every state, number and reason in it agrees with the facts. The
	 * first part matters because no list of false phrases is ever complete.
	 */
	static boolean agrees(String text, OrderFacts facts, String toolResults) {
		return saysSomethingTrue(text, facts) && !GUESS.matcher(text).find()
				&& !PROMISE.matcher(text).find() && !TIME_IN_WORDS.matcher(text).find()
				&& numbers(toolResults).containsAll(numbers(text))
				&& CLAIMS.stream().allMatch(claim -> claim.holds(text, facts));
	}

	private static boolean saysSomethingTrue(String text, OrderFacts facts) {
		if (ADMISSION.matcher(text).find()) {
			return true;
		}
		if (facts == null) {
			return pattern("(\\bno|\\bnot|n['’]t)\\b.{0,20}\\border").matcher(text).find();
		}
		String status = switch (facts.order().status()) {
			case PLACED -> facts.order().paymentStatus() == PaymentStatus.PAID ? "placed|accept|confirm" : "pay";
			case ACCEPTED -> "prepar|cook|being made|accepted";
			case READY -> "ready";
			case PICKED_UP -> "way|picked up|has (the|your) (food|order)";
			case DELIVERED -> "delivered|arrived";
			case CANCELLED -> "cancel|refund";
		};
		String reason = switch (facts.delay()) {
			case null -> "";
			case PICKUP_DELAY -> "|pick-?up|waited";
			case NO_RIDER_AVAILABLE -> "|riders";
		};
		String minutes = facts.eta() == null ? "" : "|\\b" + TemplateAnswerer.minutes(facts.eta()) + " minute";
		return pattern(status + reason + minutes).matcher(text).find();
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
	private record Claim(Pattern words, boolean mayBeNotYet, Predicate<OrderFacts> isTrue) {

		Claim(String words, boolean mayBeNotYet, Predicate<OrderFacts> isTrue) {
			this(pattern("\\b(" + words + ")\\b"), mayBeNotYet, isTrue);
		}

		boolean holds(String text, OrderFacts facts) {
			boolean truth = facts != null && isTrue.test(facts);
			Matcher matcher = words.matcher(text);
			while (matcher.find()) {
				String before = text.substring(0, matcher.start());
				if (mayBeNotYet && !truth && NOT_YET.matcher(before).find()) {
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
