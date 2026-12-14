package com.dropthepack.delivery.internal.domain;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ShipmentPhotoRepository extends JpaRepository<ShipmentPhoto, ShipmentPhoto.Key> {

    @Query("select p from ShipmentPhoto p where p.id.shipmentId = :shipmentId order by p.sortOrder")
    List<ShipmentPhoto> findByShipment(@Param("shipmentId") UUID shipmentId);
}
