package com.dropthepack.delivery.internal.domain;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface HandoverPhotoRepository extends JpaRepository<HandoverPhoto, HandoverPhoto.Key> {

    @Query("select p from HandoverPhoto p where p.id.handoverId in :ids order by p.createdAt")
    List<HandoverPhoto> findByHandoverIds(@Param("ids") Collection<java.util.UUID> ids);
}
