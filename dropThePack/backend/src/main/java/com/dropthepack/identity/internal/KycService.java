package com.dropthepack.identity.internal;

import com.dropthepack.identity.KycVerified;
import com.dropthepack.media.MediaFacade;
import com.dropthepack.media.MediaPurpose;
import com.dropthepack.shared.audit.AdminAudit;
import com.dropthepack.shared.config.DtpProperties;
import com.dropthepack.shared.web.ApiException;
import com.dropthepack.shared.web.ErrorCode;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class KycService {

    private final KycVerificationRepository kycs;
    private final AppUserRepository users;
    private final KycProvider provider;
    private final MediaFacade media;
    private final ApplicationEventPublisher events;
    private final AdminAudit audit;
    private final DtpProperties props;
    private final Clock clock;

    KycService(KycVerificationRepository kycs, AppUserRepository users, KycProvider provider, MediaFacade media,
               ApplicationEventPublisher events, AdminAudit audit, DtpProperties props, Clock clock) {
        this.kycs = kycs;
        this.users = users;
        this.provider = provider;
        this.media = media;
        this.events = events;
        this.audit = audit;
        this.props = props;
        this.clock = clock;
    }

    @Transactional
    KycProvider.Session startDigiLocker(UUID userId) {
        AppUser user = user(userId);
        if (user.getKycStatus() == AppUser.KycStatus.VERIFIED) {
            throw ApiException.invalidState("Your identity is already verified");
        }
        KycProvider.Session session = provider.createSession(props.publicBaseUrl() + "/api/v1/kyc/digilocker/callback");
        kycs.save(KycVerification.digilocker(userId, session.id(), clock.instant()));
        return session;
    }

    /** Handles the redirect back from DigiLocker. Returns the final status for the landing page. */
    @Transactional
    KycVerification.Status completeDigiLocker(String sessionId, boolean success) {
        KycVerification k = kycs.findByProviderRef(sessionId).orElseThrow(() -> ApiException.notFound("Verification"));
        if (k.getStatus() != KycVerification.Status.INITIATED) {
            return k.getStatus();
        }
        if (!success) {
            k.failed("Consent was declined");
            return k.getStatus();
        }
        KycProvider.VerifiedIdentity id = provider.fetchIdentity(sessionId);
        AppUser user = user(k.getUserId());
        String name = id.name() != null ? id.name() : user.getFullName();
        k.verified(name, id.dateOfBirth(), id.maskedDocNumber());
        user.setKycStatus(AppUser.KycStatus.VERIFIED);
        if (user.getFullName() == null || user.getFullName().isBlank()) {
            user.setFullName(name);
        }
        events.publishEvent(new KycVerified(user.getId()));
        return k.getStatus();
    }

    @Transactional
    KycVerification submitManual(UUID userId, KycVerification.DocType docType, UUID mediaId) {
        AppUser user = user(userId);
        if (user.getKycStatus() == AppUser.KycStatus.VERIFIED) {
            throw ApiException.invalidState("Your identity is already verified");
        }
        media.requireUploaded(mediaId, userId, MediaPurpose.KYC);
        KycVerification k = kycs.save(KycVerification.manual(userId, docType, mediaId, clock.instant()));
        user.setKycStatus(AppUser.KycStatus.PENDING);
        return k;
    }

    @Transactional(readOnly = true)
    KycView status(UUID userId) {
        AppUser user = user(userId);
        return kycs.findFirstByUserIdOrderByCreatedAtDesc(userId)
                .map(k -> new KycView(user.getKycStatus().name(), k.getProvider().name(), k.getDocType().name(),
                        k.getDocRefMasked(), k.getVerifiedName(), k.getRejectReason()))
                .orElse(new KycView(user.getKycStatus().name(), null, null, null, null, null));
    }

    @Transactional(readOnly = true)
    List<PendingKyc> pending() {
        return kycs.findByStatusOrderByCreatedAtAsc(KycVerification.Status.PENDING_REVIEW).stream()
                .map(k -> {
                    AppUser u = user(k.getUserId());
                    return new PendingKyc(k.getId(), u.getId(), u.getFullName(), k.getDocType().name(),
                            k.getDocMediaId() == null ? null : media.downloadUrl(k.getDocMediaId()), k.getCreatedAt());
                }).toList();
    }

    @Transactional
    void decide(UUID adminId, UUID kycId, boolean approve, String reason, String verifiedName) {
        KycVerification k = kycs.findById(kycId).orElseThrow(() -> ApiException.notFound("Verification"));
        if (k.getStatus() != KycVerification.Status.PENDING_REVIEW) {
            throw ApiException.invalidState("This request was already decided");
        }
        if (!approve && (reason == null || reason.isBlank())) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "A reason is required to reject");
        }
        k.reviewed(adminId, approve, reason, clock.instant());
        AppUser user = user(k.getUserId());
        if (approve) {
            k.verified(verifiedName != null && !verifiedName.isBlank() ? verifiedName : user.getFullName(), null, null);
            user.setKycStatus(AppUser.KycStatus.VERIFIED);
            events.publishEvent(new KycVerified(user.getId()));
        } else {
            user.setKycStatus(AppUser.KycStatus.REJECTED);
        }
        // the ID image is only needed for the review; drop the link so it is not kept longer than necessary
        k.forgetDocument();
        audit.record(adminId, approve ? "KYC_APPROVE" : "KYC_REJECT", "USER", user.getId(), reason);
    }

    private AppUser user(UUID id) {
        return users.findById(id).orElseThrow(() -> ApiException.notFound("User"));
    }

    record KycView(String status, String provider, String docType, String maskedDocNumber, String verifiedName,
                   String rejectReason) {}

    record PendingKyc(UUID kycId, UUID userId, String fullName, String docType, String documentUrl,
                      java.time.Instant submittedAt) {}
}
