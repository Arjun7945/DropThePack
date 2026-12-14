package com.dropthepack.media.internal;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface MediaAssetRepository extends JpaRepository<MediaAsset, UUID> {}
