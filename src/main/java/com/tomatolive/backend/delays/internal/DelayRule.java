package com.tomatolive.backend.delays.internal;

import com.tomatolive.backend.delays.DelayLabel;
import com.tomatolive.backend.orders.OrderView;

/** One possible reason for a delay. Rules are tried in their order, causes before effects. */
interface DelayRule {

	DelayLabel label();

	boolean matches(OrderView order);

}
