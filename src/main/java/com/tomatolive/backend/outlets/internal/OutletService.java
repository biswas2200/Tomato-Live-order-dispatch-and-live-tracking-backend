package com.tomatolive.backend.outlets.internal;

import com.tomatolive.backend.outlets.OutletDirectory;
import com.tomatolive.backend.outlets.OutletView;
import com.tomatolive.backend.shared.ApiException;
import com.tomatolive.backend.shared.GeoPoint;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
class OutletService implements OutletDirectory {

	private final OutletRepository outlets;

	@Override
	public OutletView get(UUID outletId) {
		return outlets.findById(outletId)
				.map(o -> new OutletView(o.getId(), o.getFleetId(), o.getName(), GeoPoint.from(o.getLocation())))
				.orElseThrow(() -> ApiException.notFound("OUTLET_NOT_FOUND", "No such outlet."));
	}

}
