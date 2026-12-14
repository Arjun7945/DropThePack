package com.dropthepack.partner.internal;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface PartnerProfileRepository extends JpaRepository<PartnerProfile, UUID> {

    List<PartnerProfile> findByApprovalStatusOrderByCreatedAtAsc(PartnerProfile.ApprovalStatus status);
}
