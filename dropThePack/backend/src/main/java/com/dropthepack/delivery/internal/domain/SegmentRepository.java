package com.dropthepack.delivery.internal.domain;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SegmentRepository extends JpaRepository<Segment, UUID> {


    List<Segment> findByShipmentIdOrderBySeqAscCreatedAtAsc(UUID shipmentId);

    @Query("select s from Segment s where s.shipmentId = :shipmentId and s.status in :statuses order by s.seq")
    List<Segment> findByShipmentAndStatuses(@Param("shipmentId") UUID shipmentId, @Param("statuses") Collection<SegmentStatus> statuses);

    @Query("select s from Segment s where s.partnerId = :partnerId and s.status in :statuses order by s.plannedStartAt")
    List<Segment> findByPartnerAndStatuses(@Param("partnerId") UUID partnerId, @Param("statuses") Collection<SegmentStatus> statuses);

    @Query("select s from Segment s where s.partnerId = :partnerId order by s.createdAt desc limit 100")
    List<Segment> findRecentByPartner(@Param("partnerId") UUID partnerId);

    @Query("select s from Segment s where s.status in :statuses")
    List<Segment> findAllByStatuses(@Param("statuses") Collection<SegmentStatus> statuses);

    @Query("select s from Segment s where s.status in :statuses and s.routePolyline is null order by s.createdAt desc")
    List<Segment> findWithoutRoad(@Param("statuses") Collection<SegmentStatus> statuses);

    @Query("select s from Segment s where s.status = com.dropthepack.delivery.internal.domain.SegmentStatus.OPEN and s.isReplacement = true and s.createdAt < :before and s.boostLevel < :level")
    List<Segment> findStaleReplacements(@Param("before") Instant before, @Param("level") short level);
}
