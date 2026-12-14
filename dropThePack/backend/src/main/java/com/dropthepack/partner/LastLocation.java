package com.dropthepack.partner;

import com.dropthepack.shared.geo.LatLng;
import java.time.Instant;
import java.util.UUID;

/**
 * Where a partner is and whether they are on duty. {@code point} is their last live position; while on duty around a
 * chosen place, {@code dutyPoint} and {@code dutyLabel} say which.
 */
public record LastLocation(UUID partnerId, LatLng point, Integer headingDeg, Float speedMps, boolean available,
                           Instant updatedAt, LatLng dutyPoint, String dutyLabel) {}
