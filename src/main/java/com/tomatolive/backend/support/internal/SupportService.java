package com.tomatolive.backend.support.internal;

import com.tomatolive.backend.delays.DelayLabel;
import com.tomatolive.backend.delays.DelayReasons;
import com.tomatolive.backend.orders.OrderLookup;
import com.tomatolive.backend.orders.OrderStatus;
import com.tomatolive.backend.orders.OrderView;
import com.tomatolive.backend.shared.CurrentUser;
import com.tomatolive.backend.support.OrderFacts;
import com.tomatolive.backend.support.SupportAnswerer;
import com.tomatolive.backend.support.SupportAnswerer.Reply;
import com.tomatolive.backend.tracking.OrderEta;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Collects the facts about an order and has the question answered from them. */
@Service
@RequiredArgsConstructor
class SupportService {

	private final OrderLookup orders;
	private final OrderEta eta;
	private final DelayReasons delays;
	private final SupportAnswerer answerer;

	/** The answer together with the facts behind it. Unknown facts are null. */
	record Answer(String answer, UUID orderId, OrderStatus status, Long etaSeconds, DelayLabel delayLabel,
			String answeredBy, List<String> toolsUsed, boolean cached) {
	}

	/** @param orderId null to ask about the person's latest order */
	Answer ask(CurrentUser user, String question, UUID orderId) {
		OrderView order = orderId == null ? orders.latestOf(user.id()).orElse(null) : orders.get(user, orderId);
		if (order == null) {
			Reply reply = answerer.answer(user.id().toString(), question, null);
			return new Answer(reply.text(), null, null, null, null, reply.answeredBy(), reply.toolsUsed(), reply.cached());
		}
		// Without a drop-off point only the way to the outlet is known, which is no arrival time.
		OrderFacts facts = new OrderFacts(order, order.dropoff() == null ? null : eta.of(order).orElse(null),
				delays.of(order).orElse(null));
		Reply reply = answerer.answer(user.id().toString(), question, facts);
		return new Answer(reply.text(), order.id(), order.status(),
				facts.eta() == null ? null : facts.eta().toSeconds(), facts.delay(), reply.answeredBy(),
				reply.toolsUsed(), reply.cached());
	}

}
