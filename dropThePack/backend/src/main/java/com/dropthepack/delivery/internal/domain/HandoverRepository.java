package com.dropthepack.delivery.internal.domain;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface HandoverRepository extends JpaRepository<Handover, UUID> {


    @Query("select h from Handover h where h.shipmentId = :shipmentId and h.status <> com.dropthepack.delivery.internal.domain.HandoverStatus.SUPERSEDED order by h.boundarySeq")
    List<Handover> findLive(@Param("shipmentId") UUID shipmentId);

    List<Handover> findByShipmentIdOrderByBoundarySeqAsc(UUID shipmentId);
}
