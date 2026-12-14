package com.dropthepack.identity.internal;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface KycVerificationRepository extends JpaRepository<KycVerification, UUID> {

    Optional<KycVerification> findByProviderRef(String providerRef);

    Optional<KycVerification> findFirstByUserIdOrderByCreatedAtDesc(UUID userId);

    List<KycVerification> findByStatusOrderByCreatedAtAsc(KycVerification.Status status);
}
