package com.dropthepack.delivery.internal.web;

import com.dropthepack.delivery.internal.app.HandoverService;
import com.dropthepack.shared.web.ApiException;
import com.dropthepack.shared.web.ErrorCode;
import java.util.Map;

/** Turns a code or OTP check outcome into the API's error codes, after the attempt was committed. */
final class CheckResults {

    private CheckResults() {}

    static HandoverService.HandoverState orThrow(HandoverService.CheckResult r) {
        return switch (r.outcome()) {
            case OK -> r.state();
            case INVALID -> throw new ApiException(ErrorCode.CODE_INVALID, "That code is not right",
                    Map.of("attemptsLeft", r.attemptsLeft()));
            case LOCKED -> throw new ApiException(ErrorCode.CODE_LOCKED,
                    "Too many wrong attempts. Ask for a new code.");
            case EXPIRED -> throw new ApiException(ErrorCode.CODE_EXPIRED, "This code has expired. Ask for a new one.");
        };
    }
}
