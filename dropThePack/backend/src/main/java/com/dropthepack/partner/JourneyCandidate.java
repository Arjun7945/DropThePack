package com.dropthepack.partner;

import java.util.UUID;

/** A planned journey that passes a pickup point and heads the same way as a shipment. */
public record JourneyCandidate(UUID partnerId, UUID journeyId) {}
