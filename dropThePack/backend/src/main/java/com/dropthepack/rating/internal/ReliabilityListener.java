package com.dropthepack.rating.internal;

import com.dropthepack.delivery.DeliveryEvents;
import com.dropthepack.partner.PartnerFacade;
import com.dropthepack.shared.config.DtpProperties;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

/**
 * The reliability score: points for finished legs, deductions for lateness and avoidable cancellations.
 * Each change is logged in reliability_event with the id that caused it, so a retried event never
 * counts twice.
 */
@Component
class ReliabilityListener {

    private final JdbcTemplate jdbc;
    private final PartnerFacade partners;
    private final DtpProperties props;

    ReliabilityListener(JdbcTemplate jdbc, PartnerFacade partners, DtpProperties props) {
        this.jdbc = jdbc;
        this.partners = partners;
        this.props = props;
    }

    @ApplicationModuleListener
    public void on(DeliveryEvents.SegmentCompleted e) {
        apply(e.partnerId(), props.rules().rewardLegCompleted(), "LEG_COMPLETED", e.segmentId(), false, true);
        if (e.late()) {
            apply(e.partnerId(), -props.rules().penaltyLegLate(), "LATE", e.segmentId(), false, false);
        }
    }

    @ApplicationModuleListener
    public void on(DeliveryEvents.CancellationRecorded e) {
        if (e.partnerId() == null || !e.countsAsCancellation()) {
            return;
        }
        String reason = switch (e.kind()) {
            case "DP_LATE" -> "CANCEL_LATE";
            case "DP_EMERGENCY" -> "CANCEL_EMERGENCY";
            default -> "CANCEL_AVOIDABLE";
        };
        apply(e.partnerId(), -e.penaltyPoints(), reason, e.cancellationId(), true, false);
    }

    /** Support rejected an emergency claim: the penalty that was held back now applies. */
    @ApplicationModuleListener
    public void on(DeliveryEvents.CancellationReviewed e) {
        if (!e.emergencyConfirmed() && e.penaltyPoints() > 0) {
            apply(e.partnerId(), -e.penaltyPoints(), "CANCEL_AVOIDABLE", e.cancellationId(), false, false);
        }
    }

    private void apply(UUID partnerId, int delta, String reason, UUID refId, boolean countCancellation,
                       boolean countLeg) {
        Integer seen = jdbc.queryForObject("SELECT count(*) FROM reliability_event WHERE partner_id = ? AND reason = ? AND ref_id = ?",
                Integer.class, partnerId, reason, refId);
        if (seen != null && seen > 0) {
            return;
        }
        jdbc.update("INSERT INTO reliability_event (partner_id, delta, reason, ref_id) VALUES (?,?,?,?)",
                partnerId, delta, reason, refId);
        partners.adjustReliability(partnerId, delta, countCancellation, countLeg);
    }
}
