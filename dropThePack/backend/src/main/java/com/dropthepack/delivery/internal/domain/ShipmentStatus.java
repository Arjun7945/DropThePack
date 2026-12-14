package com.dropthepack.delivery.internal.domain;

import java.util.EnumSet;
import java.util.Set;

public enum ShipmentStatus {
    DRAFT, MATCHING, AWAITING_PAYMENT, ACTIVE, IN_TRANSIT, OUT_FOR_DELIVERY,
    DELIVERED, DELIVERY_FAILED, RETURN_REQUESTED, RETURNED, CANCELLED, EXPIRED;

    /** Paid and moving: partners hold or are about to hold the parcel. */
    public static final Set<ShipmentStatus> ACTIVE_STATES = EnumSet.of(ACTIVE, IN_TRANSIT, OUT_FOR_DELIVERY, DELIVERY_FAILED);

    public static final Set<ShipmentStatus> FORMING = EnumSet.of(MATCHING, AWAITING_PAYMENT);

    public boolean isFinished() {
        return this == DELIVERED || this == RETURNED || this == CANCELLED || this == EXPIRED;
    }
}
