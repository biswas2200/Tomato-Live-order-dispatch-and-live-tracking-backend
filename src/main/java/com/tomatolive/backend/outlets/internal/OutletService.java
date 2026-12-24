package com.tomatolive.backend.outlets.internal;

import com.tomatolive.backend.outlets.EvalOutlets;
import com.tomatolive.backend.outlets.OutletDirectory;
import com.tomatolive.backend.outlets.OutletView;
import com.tomatolive.backend.shared.ApiException;
import com.tomatolive.backend.shared.GeoPoint;
import com.tomatolive.backend.shared.NewRow;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Outlets and the fleets that serve them. */
@Service
@RequiredArgsConstructor
@Transactional
class OutletService implements OutletDirectory, EvalOutlets {

	private final OutletRepository outlets;
	private final FleetRepository fleets;

	@Override
	@Transactional(readOnly = true)
	public OutletView get(UUID outletId) {
		return outlets.findById(outletId)
				.map(o -> new OutletView(o.getId(), o.getFleetId(), o.getName(), GeoPoint.from(o.getLocation())))
				.orElseThrow(() -> ApiException.notFound("OUTLET_NOT_FOUND", "No such outlet."));
	}

	@Override
	public UUID newFleet() {
		return fleets.save(new Fleet(true)).getId();
	}

	@Override
	public UUID newestFleet() {
		return fleets.findNewestEval().map(NewRow::getId).orElseGet(this::newFleet);
	}

	@Override
	public List<UUID> create(UUID fleetId, GeoPoint location, int count) {
		return outlets.saveAll(IntStream.rangeClosed(1, count)
				.mapToObj(number -> new Outlet(fleetId, "Test outlet " + number, location.toPoint())).toList())
				.stream().map(NewRow::getId).toList();
	}

}
