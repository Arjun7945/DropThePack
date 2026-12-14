package com.dropthepack.identity.internal;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface BusinessProfileRepository extends JpaRepository<BusinessProfile, UUID> {}
