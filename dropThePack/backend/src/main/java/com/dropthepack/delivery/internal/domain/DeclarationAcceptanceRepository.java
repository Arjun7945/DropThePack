package com.dropthepack.delivery.internal.domain;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DeclarationAcceptanceRepository extends JpaRepository<DeclarationAcceptance, UUID> {

    List<DeclarationAcceptance> findByShipmentId(UUID shipmentId);
}
