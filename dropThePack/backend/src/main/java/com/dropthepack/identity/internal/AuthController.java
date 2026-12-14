package com.dropthepack.identity.internal;

import com.dropthepack.shared.web.ApiException;
import com.dropthepack.shared.web.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
class AuthController {

    private final AuthService auth;

    AuthController(AuthService auth) {
        this.auth = auth;
    }

    @PostMapping("/otp/request")
    AuthService.OtpRequested request(@Valid @RequestBody OtpRequest req, HttpServletRequest http) {
        return auth.requestOtp(req.phone(), http.getRemoteAddr());
    }

    @PostMapping("/otp/verify")
    AuthService.Session verify(@Valid @RequestBody OtpVerify req) {
        AuthService.VerifyOutcome outcome = auth.checkOtp(req.phone(), req.challengeId(), req.code());
        switch (outcome) {
            case INVALID -> throw new ApiException(ErrorCode.OTP_INVALID, "The code is incorrect");
            case EXPIRED -> throw new ApiException(ErrorCode.OTP_EXPIRED, "The code has expired. Request a new one.");
            case OK -> { }
        }
        return auth.login(req.phone(), req.fullName());
    }

    @PostMapping("/refresh")
    AuthService.Session refresh(@Valid @RequestBody RefreshRequest req) {
        return auth.refresh(req.refreshToken());
    }

    @PostMapping("/logout")
    void logout(@Valid @RequestBody RefreshRequest req) {
        auth.logout(req.refreshToken());
    }

    record OtpRequest(@NotBlank String phone) {}

    record OtpVerify(@NotBlank String phone, @NotNull UUID challengeId,
                     @NotBlank @Pattern(regexp = "\\d{6}", message = "must be 6 digits") String code,
                     @Size(max = 120) String fullName) {}

    record RefreshRequest(@NotBlank String refreshToken) {}
}
