package com.dropthepack.partner.internal;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface PartnerLastLocationRepository extends JpaRepository<PartnerLastLocation, UUID> {

    @Query("select l from PartnerLastLocation l where l.available = true and (l.dutySeenAt is null or l.dutySeenAt < :before)")
    List<PartnerLastLocation> findIdleOnDuty(@Param("before") Instant before);
}
