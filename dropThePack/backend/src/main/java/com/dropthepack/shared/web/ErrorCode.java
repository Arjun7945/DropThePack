package com.dropthepack.shared.web;

import org.springframework.http.HttpStatus;

/** Stable machine-readable error codes. The web app switches on these, never on messages. */
public enum ErrorCode {
    VALIDATION_FAILED(HttpStatus.BAD_REQUEST),
    BAD_REQUEST(HttpStatus.BAD_REQUEST),
    UNAUTHENTICATED(HttpStatus.UNAUTHORIZED),
    OTP_INVALID(HttpStatus.UNAUTHORIZED),
    OTP_EXPIRED(HttpStatus.UNAUTHORIZED),
    FORBIDDEN(HttpStatus.FORBIDDEN),
    KYC_REQUIRED(HttpStatus.FORBIDDEN),
    PARTNER_NOT_APPROVED(HttpStatus.FORBIDDEN),
    NOT_FOUND(HttpStatus.NOT_FOUND),
    CONFLICT(HttpStatus.CONFLICT),
    INVALID_STATE(HttpStatus.CONFLICT),
    LEG_TAKEN(HttpStatus.CONFLICT),
    ALREADY_IN_CHAIN(HttpStatus.CONFLICT),
    OVER_CAPACITY(HttpStatus.UNPROCESSABLE_CONTENT),
    TIMING_NOT_FEASIBLE(HttpStatus.UNPROCESSABLE_CONTENT),
    DROP_POINT_INVALID(HttpStatus.UNPROCESSABLE_CONTENT),
    CODE_INVALID(HttpStatus.UNPROCESSABLE_CONTENT),
    CODE_LOCKED(HttpStatus.LOCKED),
    CODE_EXPIRED(HttpStatus.UNPROCESSABLE_CONTENT),
    PHOTO_REQUIRED(HttpStatus.UNPROCESSABLE_CONTENT),
    DECLARATIONS_REQUIRED(HttpStatus.UNPROCESSABLE_CONTENT),
    INSUFFICIENT_BALANCE(HttpStatus.UNPROCESSABLE_CONTENT),
    RATE_LIMITED(HttpStatus.TOO_MANY_REQUESTS),
    PAYMENT_FAILED(HttpStatus.PAYMENT_REQUIRED),
    INTEGRATION_ERROR(HttpStatus.BAD_GATEWAY),
    INTERNAL(HttpStatus.INTERNAL_SERVER_ERROR);

    private final HttpStatus status;

    ErrorCode(HttpStatus status) {
        this.status = status;
    }

    public HttpStatus status() {
        return status;
    }
}
