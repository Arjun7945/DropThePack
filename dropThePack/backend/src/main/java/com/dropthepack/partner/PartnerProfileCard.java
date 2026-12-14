package com.dropthepack.partner;

import java.math.BigDecimal;
import java.util.UUID;

/** What a sender (or an adjacent partner) sees about a partner: the storyboard's "partner profile". */
public record PartnerProfileCard(UUID partnerId, String fullName, String photoUrl, boolean verified,
                                 BigDecimal ratingAvg, int ratingCount, int reliabilityPoints, int completedLegs,
                                 int cancellationCount, String transportMode, VehicleView vehicle) {}
