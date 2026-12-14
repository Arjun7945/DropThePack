package com.dropthepack.shared.config;

import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Every tunable value of the platform in one place, bound from {@code dtp.*} in application.yml.
 * Secrets come from environment variables (see backend/.env.example), never from source control.
 */
@ConfigurationProperties(prefix = "dtp")
public record DtpProperties(
        String environment,   // development | production
        String publicBaseUrl,
        String webAppUrl,
        Security security,
        Integrations integrations,
        Google google,
        Msg91 msg91,
        Razorpay razorpay,
        Setu setu,
        Firebase firebase,
        Storage storage,
        Matching matching,
        Pricing pricing,
        Rules rules,
        List<String> adminPhones) {

    public boolean production() {
        return "production".equalsIgnoreCase(environment);
    }

    /** One-time codes may be shown on screen: only on a development server that sends no real SMS. */
    public boolean showsTestCodes() {
        return !production() && "log".equals(integrations.sms());
    }

    public record Security(
            String jwtSecret,
            Duration accessTokenTtl,
            Duration refreshTokenTtl,
            String encryptionKey,
            String hmacKey,
            List<String> corsAllowedOrigins) {}

    /** Which implementation each integration uses: "fake" for local/demo, or the real provider. */
    public record Integrations(
            String routes,   // fake | google
            String sms,      // log | msg91
            String payment,  // fake | razorpay
            String kyc,      // fake | setu
            String push,     // log | fcm
            String storage   // local | s3
    ) {}

    public record Google(String apiKey, String regionCode) {}

    public record Msg91(String authKey, String loginOtpTemplateId, String deliveryOtpTemplateId,
                        String trackingLinkTemplateId, String baseUrl) {}

    public record Razorpay(String keyId, String keySecret, String webhookSecret, String payoutAccountNumber, String baseUrl) {}

    public record Setu(String clientId, String clientSecret, String productInstanceId, String baseUrl) {}

    public record Firebase(String credentialsFile, String projectId) {}

    public record Storage(String bucket, String endpoint, String region, String accessKey, String secretKey,
                          String localDir, Duration urlTtl) {}

    /** Values per speed tier; see section 6 of the architecture document. */
    public record Matching(
            TierRules quick,
            TierRules medium,
            TierRules normal,
            int minProgressMeters,
            int dropSnapMeters,
            Duration dutyIdleTimeout,
            Duration handoverBuffer,
            Duration paymentWindow,
            Duration replacementBoostAfter,
            Duration replacementEscalateAfter,
            double replacementBoost,
            double replacementBoostSecond,
            Duration lateGrace) {

        public TierRules forTier(String tier) {
            return switch (tier) {
                case "QUICK" -> quick;
                case "MEDIUM" -> medium;
                default -> normal;
            };
        }
    }

    public record TierRules(int corridorHalfWidthMeters, int pickupRadiusMeters, Duration maxHandoverWait,
                            double scheduleSlack, double priceMultiplier, Duration matchingAllowance) {}

    public record Pricing(long basePaise, long perKmPaise, long perKgPaise, long minPaise,
                          int platformFeeBasisPoints, long cancelAfterActiveFeePaise,
                          double returnRewardMultiplier) {}

    public record Rules(
            boolean kycRequiredForSender,
            boolean partnerAutoApprove,
            int cancelCutoffMinutes,
            int penaltyAvoidableSmall,
            int penaltyAvoidable,
            int penaltyLate,
            int rewardLegCompleted,
            int penaltyLegLate,
            Duration codeTtl,
            Duration otpTtl,
            int maxCodeAttempts,
            int maxOtpResends) {}
}
