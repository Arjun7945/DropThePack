package com.dropthepack.delivery.internal.domain;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CancellationRepository extends JpaRepository<Cancellation, UUID> {

    List<Cancellation> findByStatusOrderByCreatedAtAsc(Cancellation.Status status);

    List<Cancellation> findByShipmentIdOrderByCreatedAtAsc(UUID shipmentId);
}
