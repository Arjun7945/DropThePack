package com.dropthepack.delivery.internal.app;

import com.dropthepack.delivery.DeliveryFacade.Relation;
import com.dropthepack.delivery.internal.domain.Segment;
import com.dropthepack.delivery.internal.domain.SegmentRepository;
import com.dropthepack.delivery.internal.domain.SegmentStatus;
import com.dropthepack.delivery.internal.domain.Shipment;
import com.dropthepack.delivery.internal.domain.ShipmentRepository;
import com.dropthepack.identity.IdentityFacade;
import com.dropthepack.shared.security.Roles;
import com.dropthepack.shared.web.ApiException;
import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Who may see what. A partner keeps access to a shipment while they hold, held or will hold the parcel;
 * a partner who gave up a leg before collecting it loses access. Unknown shipments and shipments the
 * viewer has no part in both answer "not found", so ids cannot be probed.
 */
@Component
public class AccessPolicy {

    private static final Set<SegmentStatus> INVOLVED = EnumSet.of(SegmentStatus.RESERVED, SegmentStatus.CONFIRMED,
            SegmentStatus.IN_CUSTODY, SegmentStatus.HANDOFF_PENDING, SegmentStatus.COMPLETED, SegmentStatus.REPLACED);

    private final ShipmentRepository shipments;
    private final SegmentRepository segments;
    private final IdentityFacade identity;

    AccessPolicy(ShipmentRepository shipments, SegmentRepository segments, IdentityFacade identity) {
        this.shipments = shipments;
        this.segments = segments;
        this.identity = identity;
    }

    public Relation relation(Shipment s, UUID userId) {
        if (userId == null) {
            return Relation.NONE;
        }
        if (userId.equals(s.getSenderId())) {
            return Relation.SENDER;
        }
        if (userId.equals(s.getInitialCustodianId())) {
            return Relation.RETURN_GIVER;
        }
        Relation best = Relation.NONE;
        for (Segment seg : segments.findByShipmentIdOrderBySeqAscCreatedAtAsc(s.getId())) {
            if (userId.equals(seg.getPartnerId()) && INVOLVED.contains(seg.getStatus())) {
                if (seg.isFinal()) {
                    return Relation.FINAL_DP;
                }
                best = Relation.INTERMEDIATE_DP;
            }
        }
        if (best == Relation.NONE && isStaff(userId)) {
            return Relation.STAFF;
        }
        return best;
    }

    public boolean isStaff(UUID userId) {
        return identity.find(userId)
                .map(u -> u.roles().contains(Roles.ADMIN) || u.roles().contains(Roles.SUPPORT))
                .orElse(false);
    }

    /** The shipment if the user is its sender (or staff); otherwise not found. */
    public Shipment requireSenderOrStaff(UUID shipmentId, UUID userId) {
        Shipment s = shipments.findById(shipmentId).orElseThrow(() -> ApiException.notFound("Shipment"));
        if (!userId.equals(s.getSenderId()) && !isStaff(userId)) {
            throw ApiException.notFound("Shipment");
        }
        return s;
    }
}
