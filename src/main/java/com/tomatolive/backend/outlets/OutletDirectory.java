package com.tomatolive.backend.outlets;

import java.util.UUID;

/** Looks up outlets. */
public interface OutletDirectory {

	/** Returns the outlet, or refuses with OUTLET_NOT_FOUND. */
	OutletView get(UUID outletId);

}
