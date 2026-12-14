package com.dropthepack.payment.internal;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface PayoutRepository extends JpaRepository<Payout, UUID> {


    Optional<Payout> findByProviderRef(String providerRef);

    List<Payout> findTop50ByPartnerIdOrderByRequestedAtDesc(UUID partnerId);

    List<Payout> findByStatusOrderByRequestedAtAsc(Payout.Status status);
}
