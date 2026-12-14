package com.dropthepack.partner.internal;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface PartnerJourneyRepository extends JpaRepository<PartnerJourney, UUID> {

    List<PartnerJourney> findTop50ByPartnerIdOrderByDepartureAtDesc(UUID partnerId);
}
