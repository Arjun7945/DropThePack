package com.dropthepack.partner;

import java.math.BigDecimal;
import java.util.UUID;

/** Read-only view of a partner's profile for other modules. */
public record PartnerSnapshot(
        UUID partnerId,
        String approvalStatus,
        String defaultMode,
        int maxWeightG,
        int maxLengthMm,
        int maxWidthMm,
        int maxHeightMm,
        int maxParcels,
        BigDecimal ratingAvg,
        int ratingCount,
        int reliabilityPoints,
        int completedLegs,
        int cancellationCount) {

    public boolean approved() {
        return "APPROVED".equals(approvalStatus);
    }
}
