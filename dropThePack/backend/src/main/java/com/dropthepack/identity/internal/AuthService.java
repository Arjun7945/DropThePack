package com.dropthepack.identity.internal;

import com.dropthepack.identity.UserRegistered;
import com.dropthepack.messaging.SmsGateway;
import com.dropthepack.shared.config.DtpProperties;
import com.dropthepack.shared.crypto.FieldCipher;
import com.dropthepack.shared.crypto.Hasher;
import com.dropthepack.shared.crypto.PhoneNumbers;
import com.dropthepack.shared.crypto.SecureCodes;
import com.dropthepack.shared.security.JwtTokenService;
import com.dropthepack.shared.security.Roles;
import com.dropthepack.shared.web.ApiException;
import com.dropthepack.shared.web.ErrorCode;
import com.dropthepack.shared.web.RateLimiter;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Phone + OTP login. Attempts are counted in their own committed transaction (the verify method
 * returns an outcome instead of throwing), so a wrong code is never "rolled back".
 */
@Service
class AuthService {

    static final Duration OTP_TTL = Duration.ofMinutes(5);
    static final int MAX_ATTEMPTS = 5;

    private final AppUserRepository users;
    private final OtpChallengeRepository challenges;
    private final RefreshTokenRepository refreshTokens;
    private final SmsGateway sms;
    private final FieldCipher cipher;
    private final Hasher hasher;
    private final JwtTokenService jwt;
    private final RateLimiter limiter;
    private final DtpProperties props;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    AuthService(AppUserRepository users, OtpChallengeRepository challenges, RefreshTokenRepository refreshTokens,
                SmsGateway sms, FieldCipher cipher, Hasher hasher, JwtTokenService jwt, RateLimiter limiter,
                DtpProperties props, ApplicationEventPublisher events, Clock clock) {
        this.users = users;
        this.challenges = challenges;
        this.refreshTokens = refreshTokens;
        this.sms = sms;
        this.cipher = cipher;
        this.hasher = hasher;
        this.jwt = jwt;
        this.limiter = limiter;
        this.props = props;
        this.events = events;
        this.clock = clock;
    }

    @Transactional
    OtpRequested requestOtp(String rawPhone, String clientIp) {
        String phone = PhoneNumbers.normalize(rawPhone);
        limiter.check("otp-phone", phone, 3, Duration.ofMinutes(15));
        limiter.check("otp-ip", clientIp, 20, Duration.ofMinutes(15));
        String code = SecureCodes.numeric(6);
        OtpChallenge challenge = challenges.save(new OtpChallenge(hasher.hmac("phone", phone),
                hasher.hmac("login-otp", code), clock.instant().plus(OTP_TTL)));
        sms.sendLoginOtp(phone, code);
        return new OtpRequested(challenge.getId(), OTP_TTL.toSeconds(), props.showsTestCodes() ? code : null);
    }

    /** Validates the code and records the attempt. Never throws for a wrong code. */
    @Transactional
    VerifyOutcome checkOtp(String rawPhone, UUID challengeId, String code) {
        String phone = PhoneNumbers.normalize(rawPhone);
        OtpChallenge c = challenges.findById(challengeId).orElse(null);
        Instant now = clock.instant();
        if (c == null || !c.getPhoneHash().equals(hasher.hmac("phone", phone)) || c.getConsumedAt() != null) {
            return VerifyOutcome.INVALID;
        }
        if (now.isAfter(c.getExpiresAt()) || c.getAttempts() >= MAX_ATTEMPTS) {
            return VerifyOutcome.EXPIRED;
        }
        if (!hasher.matches("login-otp", code == null ? "" : code.trim(), c.getCodeHash())) {
            c.failedAttempt();
            return VerifyOutcome.INVALID;
        }
        c.consume(now);
        return VerifyOutcome.OK;
    }

    /** Called only after {@link #checkOtp} returned OK. Creates the account on first login. */
    @Transactional
    Session login(String rawPhone, String fullName) {
        String phone = PhoneNumbers.normalize(rawPhone);
        String phoneHash = hasher.hmac("phone", phone);
        boolean created = false;
        AppUser user = users.findByPhoneHash(phoneHash).orElse(null);
        if (user == null) {
            user = new AppUser(cipher.encrypt(phone), phoneHash);
            user.getRoles().add(Roles.SENDER);
            if (fullName != null && !fullName.isBlank()) {
                user.setFullName(fullName.trim());
            }
            user = users.save(user);
            created = true;
        }
        if (!user.isActive()) {
            throw new ApiException(ErrorCode.FORBIDDEN, "This account is suspended. Contact support.");
        }
        user.markPhoneVerified();
        if (props.adminPhones() != null && props.adminPhones().contains(phone)) {
            user.getRoles().add(Roles.ADMIN);
        }
        if (created) {
            events.publishEvent(new UserRegistered(user.getId()));
        }
        return issue(user, created);
    }

    @Transactional
    Session refresh(String rawRefreshToken) {
        RefreshToken token = refreshTokens.findByTokenHash(hasher.hmac("refresh", rawRefreshToken))
                .orElseThrow(() -> new ApiException(ErrorCode.UNAUTHENTICATED, "Session expired. Sign in again."));
        Instant now = clock.instant();
        if (token.getRevokedAt() != null) {
            // reuse of a rotated token: assume theft and end every session of this user
            refreshTokens.revokeAll(token.getUserId(), now);
            throw new ApiException(ErrorCode.UNAUTHENTICATED, "Session expired. Sign in again.");
        }
        if (now.isAfter(token.getExpiresAt())) {
            throw new ApiException(ErrorCode.UNAUTHENTICATED, "Session expired. Sign in again.");
        }
        token.revoke(now);
        AppUser user = users.findById(token.getUserId())
                .filter(AppUser::isActive)
                .orElseThrow(() -> new ApiException(ErrorCode.UNAUTHENTICATED, "Account unavailable"));
        return issue(user, false);
    }

    @Transactional
    void logout(String rawRefreshToken) {
        refreshTokens.findByTokenHash(hasher.hmac("refresh", rawRefreshToken)).ifPresent(t -> t.revoke(clock.instant()));
    }

    private Session issue(AppUser user, boolean newUser) {
        JwtTokenService.IssuedToken access = jwt.issueAccessToken(user.getId(), user.getRoles());
        String refresh = SecureCodes.token(32);
        refreshTokens.save(new RefreshToken(user.getId(), hasher.hmac("refresh", refresh),
                clock.instant().plus(props.security().refreshTokenTtl())));
        return new Session(access.value(), access.expiresAt(), refresh, user.getId(), newUser,
                user.getFullName() == null || user.getFullName().isBlank());
    }

    enum VerifyOutcome { OK, INVALID, EXPIRED }

    record OtpRequested(UUID challengeId, long expiresInSeconds, String devCode) {}

    record Session(String accessToken, Instant accessTokenExpiresAt, String refreshToken, UUID userId,
                   boolean newUser, boolean profileIncomplete) {}
}
