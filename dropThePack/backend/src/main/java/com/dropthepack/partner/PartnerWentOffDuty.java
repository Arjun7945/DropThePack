package com.dropthepack.partner;

import java.util.UUID;

/** The app switched a partner off duty because it had not heard from them for hours. */
public record PartnerWentOffDuty(UUID partnerId) {}
