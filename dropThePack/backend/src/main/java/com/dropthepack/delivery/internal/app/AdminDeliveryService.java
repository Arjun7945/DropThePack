package com.dropthepack.delivery.internal.app;

import com.dropthepack.delivery.DeliveryEvents;
import com.dropthepack.delivery.internal.domain.Cancellation;
import com.dropthepack.delivery.internal.domain.CancellationRepository;
import com.dropthepack.delivery.internal.domain.SegmentRepository;
import com.dropthepack.delivery.internal.domain.Shipment;
import com.dropthepack.delivery.internal.domain.ShipmentRepository;
import com.dropthepack.delivery.internal.domain.ShipmentStatus;
import com.dropthepack.shared.audit.AdminAudit;
import com.dropthepack.shared.config.DtpProperties;
import com.dropthepack.shared.web.ApiException;
import com.dropthepack.shared.web.PageResponse;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Support console: browse shipments, find stuck ones, and review emergency cancellations. */
@Service
public class AdminDeliveryService {

    private final ShipmentRepository shipments;
    private final SegmentRepository segments;
    private final CancellationRepository cancellations;
    private final ViewAssembler views;
    private final AdminAudit audit;
    private final ApplicationEventPublisher events;
    private final DtpProperties props;
    private final Clock clock;

    AdminDeliveryService(ShipmentRepository shipments, SegmentRepository segments, CancellationRepository cancellations,
                         ViewAssembler views, AdminAudit audit, ApplicationEventPublisher events, DtpProperties props,
                         Clock clock) {
        this.shipments = shipments;
        this.segments = segments;
        this.cancellations = cancellations;
        this.views = views;
        this.audit = audit;
        this.events = events;
        this.props = props;
        this.clock = clock;
    }

    public record CancellationView(UUID id, UUID shipmentId, String publicCode, UUID segmentId, UUID partnerId,
                                   String actorRole, String kind, String reasonCode, String reasonText,
                                   Integer minutesBeforeDue, boolean custodyHeld, String status, int penaltyPoints,
                                   long feePaise, Instant createdAt) {}

    @Transactional(readOnly = true)
    public PageResponse<Views.ShipmentSummary> shipments(String status, boolean stuckOnly, int page, int size) {
        PageRequest pr = PageRequest.of(Math.max(0, page), Math.min(100, Math.max(1, size)));
        Page<Shipment> result;
        if (stuckOnly) {
            result = shipments.findByNeedsReplacementTrueOrderByUpdatedAtAsc(pr);
        } else if (status != null && !status.isBlank()) {
            ShipmentStatus st;
            try {
                st = ShipmentStatus.valueOf(status);
            } catch (IllegalArgumentException e) {
                throw ApiException.badRequest("Unknown status " + status);
            }
            result = shipments.findByStatusOrderByCreatedAtDesc(st, pr);
        } else {
            result = shipments.findAllByOrderByCreatedAtDesc(pr);
        }
        return PageResponse.of(result, views::summary);
    }

    @Transactional(readOnly = true)
    public Views.ShipmentDetail byCode(String publicCode) {
        return shipments.findByPublicCode(publicCode.strip().toUpperCase())
                .map(views::detail)
                .orElseThrow(() -> ApiException.notFound("Shipment"));
    }

    @Transactional(readOnly = true)
    public List<CancellationView> cancellations(String status) {
        Cancellation.Status st;
        try {
            st = Cancellation.Status.valueOf(status == null ? "PENDING_REVIEW" : status);
        } catch (IllegalArgumentException e) {
            throw ApiException.badRequest("Unknown status " + status);
        }
        return cancellations.findByStatusOrderByCreatedAtAsc(st).stream().map(this::view).toList();
    }

    @Transactional
    public CancellationView review(UUID staffId, UUID cancellationId, boolean emergencyConfirmed, String note) {
        Cancellation c = cancellations.findById(cancellationId).orElseThrow(() -> ApiException.notFound("Cancellation"));
        if (c.getStatus() != Cancellation.Status.PENDING_REVIEW) {
            throw ApiException.invalidState("This cancellation was already reviewed");
        }
        int penalty = c.isCustodyHeld() ? props.rules().penaltyLate() : props.rules().penaltyAvoidable();
        c.review(staffId, emergencyConfirmed, penalty, clock.instant());
        UUID partnerId = partnerOf(c);
        audit.record(staffId, emergencyConfirmed ? "CANCELLATION_EMERGENCY_ACCEPTED" : "CANCELLATION_EMERGENCY_REJECTED",
                "CANCELLATION", c.getId(), note);
        if (partnerId != null) {
            events.publishEvent(new DeliveryEvents.CancellationReviewed(c.getId(), partnerId, emergencyConfirmed,
                    c.getPenaltyPoints()));
        }
        return view(c);
    }

    private UUID partnerOf(Cancellation c) {
        return c.getSegmentId() == null ? null : segments.findById(c.getSegmentId()).map(s -> s.getPartnerId()).orElse(null);
    }

    private CancellationView view(Cancellation c) {
        String code = shipments.findById(c.getShipmentId()).map(Shipment::getPublicCode).orElse(null);
        return new CancellationView(c.getId(), c.getShipmentId(), code, c.getSegmentId(), partnerOf(c), c.getActorRole(),
                c.getKind().name(), c.getReasonCode(), c.getReasonText(), c.getMinutesBeforeDue(), c.isCustodyHeld(),
                c.getStatus().name(), c.getPenaltyPoints(), c.getFeePaise(), c.getCreatedAt());
    }
}
