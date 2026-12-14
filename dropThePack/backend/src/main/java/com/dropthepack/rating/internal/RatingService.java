package com.dropthepack.rating.internal;

import com.dropthepack.delivery.DeliveryFacade;
import com.dropthepack.delivery.DeliveryFacade.HandoverFact;
import com.dropthepack.delivery.DeliveryFacade.LegFact;
import com.dropthepack.delivery.DeliveryFacade.ShipmentFacts;
import com.dropthepack.identity.IdentityFacade;
import com.dropthepack.partner.PartnerFacade;
import com.dropthepack.shared.web.ApiException;
import com.dropthepack.shared.web.ErrorCode;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Who may rate whom: the sender rates every partner who carried their parcel; partners rate the
 * partner they exchanged it with; the receiver rates the final partner from the tracking page.
 * Each pair rates once per shipment.
 */
@Service
class RatingService {

    private static final Set<String> FINISHED = Set.of("DELIVERED", "RETURNED");
    private static final Set<String> CARRIED = Set.of("COMPLETED", "REPLACED", "IN_CUSTODY", "HANDOFF_PENDING");

    private final JdbcTemplate jdbc;
    private final DeliveryFacade delivery;
    private final PartnerFacade partners;
    private final IdentityFacade identity;

    RatingService(JdbcTemplate jdbc, DeliveryFacade delivery, PartnerFacade partners, IdentityFacade identity) {
        this.jdbc = jdbc;
        this.delivery = delivery;
        this.partners = partners;
        this.identity = identity;
    }

    record Rateable(UUID partnerId, String name, String context, boolean alreadyRated) {}

    record Scores(int stars, Integer punctuality, Integer communication, Integer care, String comment) {}

    @Transactional(readOnly = true)
    public List<Rateable> rateable(UUID userId, UUID shipmentId) {
        ShipmentFacts f = delivery.facts(shipmentId);
        List<Rateable> out = new ArrayList<>();
        for (Target t : targets(f, userId)) {
            out.add(new Rateable(t.partnerId(), identity.find(t.partnerId()).map(u -> u.fullName()).orElse(null),
                    t.context(), exists(shipmentId, t.context(), userId, t.partnerId())));
        }
        return out;
    }

    @Transactional
    public void rate(UUID raterId, UUID shipmentId, UUID rateeId, Scores s) {
        ShipmentFacts f = delivery.facts(shipmentId);
        Target target = targets(f, raterId).stream().filter(t -> t.partnerId().equals(rateeId)).findFirst()
                .orElseThrow(() -> ApiException.forbidden("You cannot rate this person for this shipment"));
        save(shipmentId, raterId, rateeId, target.context(), s);
    }

    /** The receiver rates the final partner through the tracking link (no account). */
    @Transactional
    public void rateAsReceiver(String token, Scores s) {
        DeliveryFacade.ReceiverView v = delivery.receiverView(token).orElseThrow(() -> ApiException.notFound("Tracking link"));
        if (!"DELIVERED".equals(v.status()) || v.finalPartnerId() == null) {
            throw ApiException.invalidState("You can rate once the parcel is delivered");
        }
        save(v.shipmentId(), null, v.finalPartnerId(), "RECEIVER_TO_DP", s);
    }

    private void save(UUID shipmentId, UUID raterId, UUID rateeId, String context, Scores s) {
        if (exists(shipmentId, context, raterId, rateeId)) {
            throw new ApiException(ErrorCode.CONFLICT, "You already rated this");
        }
        jdbc.update("""
                INSERT INTO rating (shipment_id, rater_id, ratee_id, context, stars, punctuality, communication, care, comment)
                VALUES (?,?,?,?,?,?,?,?,?)
                """, shipmentId, raterId, rateeId, context, s.stars(), s.punctuality(), s.communication(), s.care(),
                s.comment() == null ? null : s.comment().strip());
        partners.applyRating(rateeId, s.stars());
    }

    private boolean exists(UUID shipmentId, String context, UUID raterId, UUID rateeId) {
        Integer n = jdbc.queryForObject("""
                SELECT count(*) FROM rating WHERE shipment_id = ? AND context = ? AND ratee_id = ?
                  AND COALESCE(rater_id, '00000000-0000-0000-0000-000000000000'::uuid)
                      = COALESCE(?::uuid, '00000000-0000-0000-0000-000000000000'::uuid)
                """, Integer.class, shipmentId, context, rateeId, raterId);
        return n != null && n > 0;
    }

    private record Target(UUID partnerId, String context) {}

    private List<Target> targets(ShipmentFacts f, UUID userId) {
        Set<Target> out = new LinkedHashSet<>();
        if (userId.equals(f.senderId())) {
            if (!FINISHED.contains(f.status())) {
                return List.of();
            }
            for (LegFact leg : f.legs()) {
                if (CARRIED.contains(leg.status()) && !leg.partnerId().equals(userId)) {
                    out.add(new Target(leg.partnerId(), "SENDER_TO_DP"));
                }
            }
            return new ArrayList<>(out);
        }
        for (HandoverFact h : f.handovers()) {
            boolean done = "COMPLETED".equals(h.status()) || "COMPLETED_WITH_ISSUE".equals(h.status());
            if (!done || !"RELAY".equals(h.type()) || h.giverId() == null || h.takerId() == null) {
                continue;
            }
            if (userId.equals(h.giverId())) {
                out.add(new Target(h.takerId(), "DP_TO_DP"));
            } else if (userId.equals(h.takerId())) {
                out.add(new Target(h.giverId(), "DP_TO_DP"));
            }
        }
        return new ArrayList<>(out);
    }
}
