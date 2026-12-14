package com.dropthepack.identity;

import java.util.UUID;

/** Published when a user's identity verification succeeds. */
public record KycVerified(UUID userId) {}
