package com.tomatolive.backend.outlets.internal;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface OutletRepository extends JpaRepository<Outlet, UUID> {
}
