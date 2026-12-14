package com.dropthepack.delivery.internal.domain;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ShipmentRepository extends JpaRepository<Shipment, UUID> {

    Optional<Shipment> findByTrackingTokenHash(String hash);

    Optional<Shipment> findByPublicCode(String publicCode);

    Page<Shipment> findBySenderIdOrderByCreatedAtDesc(UUID senderId, Pageable pageable);

    Page<Shipment> findBySenderIdAndStatusInOrderByCreatedAtDesc(UUID senderId, Collection<ShipmentStatus> statuses, Pageable pageable);

    @Query("select s.id from Shipment s where s.status = :status and s.matchDeadline < :now")
    List<UUID> findMatchingPastDeadline(@Param("status") ShipmentStatus status, @Param("now") Instant now);

    @Query("select s.id from Shipment s where s.status = com.dropthepack.delivery.internal.domain.ShipmentStatus.AWAITING_PAYMENT and s.paymentDueBy < :now")
    List<UUID> findPaymentOverdue(@Param("now") Instant now);

    Optional<Shipment> findFirstByParentShipmentIdOrderByCreatedAtDesc(UUID parentId);

    Page<Shipment> findByStatusOrderByCreatedAtDesc(ShipmentStatus status, Pageable pageable);

    Page<Shipment> findAllByOrderByCreatedAtDesc(Pageable pageable);

    Page<Shipment> findByNeedsReplacementTrueOrderByUpdatedAtAsc(Pageable pageable);
}
