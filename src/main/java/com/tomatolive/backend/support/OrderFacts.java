package com.tomatolive.backend.support;

import com.tomatolive.backend.delays.DelayLabel;
import com.tomatolive.backend.orders.OrderView;
import java.time.Duration;

/**
 * Everything an answer may be based on.
 *
 * @param eta   null when it cannot be estimated
 * @param delay null when no delay was found
 */
public record OrderFacts(OrderView order, Duration eta, DelayLabel delay) {
}
