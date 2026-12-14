package com.dropthepack.partner.internal;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface VehicleRepository extends JpaRepository<Vehicle, UUID> {

    List<Vehicle> findByPartnerIdAndActiveTrueOrderByCreatedAtAsc(UUID partnerId);

    /** At most one: active registration numbers are unique (ux_vehicle_reg). */
    Optional<Vehicle> findByRegNumberAndActiveTrue(String regNumber);
}
