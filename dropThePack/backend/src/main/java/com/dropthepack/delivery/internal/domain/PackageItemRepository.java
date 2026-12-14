package com.dropthepack.delivery.internal.domain;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PackageItemRepository extends JpaRepository<PackageItem, UUID> {

    List<PackageItem> findByShipmentId(UUID shipmentId);

    List<PackageItem> findByShipmentIdIn(Collection<UUID> shipmentIds);

    void deleteByShipmentId(UUID shipmentId);
}
