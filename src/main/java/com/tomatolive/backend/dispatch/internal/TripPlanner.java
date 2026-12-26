package com.tomatolive.backend.dispatch.internal;

import com.tomatolive.backend.shared.GeoPoint;
import java.util.Optional;
import lombok.RequiredArgsConstructor;

/** Decides whether two orders of one outlet fit into one trip, and who is served first. */
@RequiredArgsConstructor
class TripPlanner {

	private final int maxExtraMetres;

	/** @param extraMetres how much longer the way of the second customer gets. The first loses nothing */
	record Trip(boolean firstGoesFirst, double extraMetres) {
	}

	/** Returns the better sequence, or nothing when the extra way is too long or an address is missing. */
	Optional<Trip> plan(GeoPoint outlet, GeoPoint first, GeoPoint second) {
		if (first == null || second == null) {
			return Optional.empty();
		}
		double toFirst = outlet.metresTo(first);
		double toSecond = outlet.metresTo(second);
		double between = first.metresTo(second);
		double extraForSecond = toFirst + between - toSecond;
		double extraForFirst = toSecond + between - toFirst;
		Trip better = extraForSecond <= extraForFirst ? new Trip(true, extraForSecond) : new Trip(false, extraForFirst);
		return better.extraMetres() <= maxExtraMetres ? Optional.of(better) : Optional.empty();
	}

}
