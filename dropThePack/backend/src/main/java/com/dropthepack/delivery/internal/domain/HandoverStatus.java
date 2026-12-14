package com.dropthepack.delivery.internal.domain;

public enum HandoverStatus {
    SCHEDULED, CODE_ISSUED, LOCKED, CODE_VERIFIED, CONDITION_RECORDED, PHOTO_CAPTURED, OTP_SENT,
    COMPLETED, COMPLETED_WITH_ISSUE, FAILED, SUPERSEDED;

    public boolean isDone() {
        return this == COMPLETED || this == COMPLETED_WITH_ISSUE;
    }
}
