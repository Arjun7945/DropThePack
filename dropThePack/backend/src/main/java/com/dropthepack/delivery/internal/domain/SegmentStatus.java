package com.dropthepack.delivery.internal.domain;

import java.util.EnumSet;
import java.util.Set;

public enum SegmentStatus {
    OPEN, RESERVED, CONFIRMED, IN_CUSTODY, HANDOFF_PENDING, COMPLETED, RELEASED, REPLACED, VOID;

    /** Rows that occupy a position in the chain (see the ux_segment_live_seq index). */
    public static final Set<SegmentStatus> LIVE = EnumSet.of(OPEN, RESERVED, CONFIRMED, IN_CUSTODY, HANDOFF_PENDING, COMPLETED);

    /** A partner is committed to the leg. */
    public static final Set<SegmentStatus> COMMITTED = EnumSet.of(RESERVED, CONFIRMED, IN_CUSTODY, HANDOFF_PENDING, COMPLETED);

    public boolean isLive() {
        return LIVE.contains(this);
    }
}
