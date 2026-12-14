package com.dropthepack.support.internal;

import com.dropthepack.delivery.DeliveryFacade;
import com.dropthepack.delivery.DeliveryFacade.Relation;
import com.dropthepack.media.MediaFacade;
import com.dropthepack.media.MediaPurpose;
import com.dropthepack.shared.audit.AdminAudit;
import com.dropthepack.shared.web.ApiException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class IncidentService {

    static final Set<String> TYPES = Set.of("DAMAGE", "TAMPERING", "MISSING_ITEM", "RECEIVER_UNAVAILABLE",
            "SUSPECTED_PROHIBITED", "SAFETY", "LATE", "REPLACEMENT_STALLED", "OTHER");
    private static final Set<String> STATUSES = Set.of("OPEN", "INVESTIGATING", "RESOLVED", "REJECTED");

    private final JdbcTemplate jdbc;
    private final DeliveryFacade delivery;
    private final MediaFacade media;
    private final AdminAudit audit;

    IncidentService(JdbcTemplate jdbc, DeliveryFacade delivery, MediaFacade media, AdminAudit audit) {
        this.jdbc = jdbc;
        this.delivery = delivery;
        this.media = media;
        this.audit = audit;
    }

    record Incident(UUID id, UUID shipmentId, UUID handoverId, UUID reportedBy, String reporterRole, String type,
                    String description, String status, String resolution, UUID assignedTo, Instant createdAt,
                    Instant resolvedAt, List<String> photoUrls) {}

    @Transactional
    public Incident report(UUID userId, UUID shipmentId, UUID handoverId, String type, String description,
                           List<UUID> photoIds) {
        Relation rel = delivery.relation(shipmentId, userId);
        String role = switch (rel) {
            case SENDER -> "SENDER";
            case INTERMEDIATE_DP, FINAL_DP, RETURN_GIVER -> "PARTNER";
            default -> throw ApiException.notFound("Shipment");
        };
        if (!TYPES.contains(type) || "REPLACEMENT_STALLED".equals(type)) {
            throw ApiException.badRequest("Unknown incident type");
        }
        UUID id = insert(shipmentId, handoverId, userId, role, type, description);
        if (photoIds != null) {
            for (UUID m : photoIds) {
                media.requireUploaded(m, userId, MediaPurpose.INCIDENT, MediaPurpose.HANDOVER, MediaPurpose.PICKUP,
                        MediaPurpose.DELIVERY);
                jdbc.update("INSERT INTO incident_photo (incident_id, media_id) VALUES (?,?) ON CONFLICT DO NOTHING", id, m);
            }
        }
        return get(id);
    }

    @Transactional
    public void reportAsReceiver(String token, String type, String description) {
        DeliveryFacade.ReceiverView v = delivery.receiverView(token).orElseThrow(() -> ApiException.notFound("Tracking link"));
        if (!TYPES.contains(type) || "REPLACEMENT_STALLED".equals(type)) {
            throw ApiException.badRequest("Unknown incident type");
        }
        insert(v.shipmentId(), null, null, "RECEIVER", type, description);
    }

    /** System incidents are opened once per shipment and type while one is still open. */
    @Transactional
    public void openSystemIncident(UUID shipmentId, UUID handoverId, UUID reporterId, String role, String type,
                                   String description) {
        Integer open = jdbc.queryForObject("""
                SELECT count(*) FROM incident WHERE shipment_id = ? AND type = ? AND status IN ('OPEN','INVESTIGATING')
                  AND handover_id IS NOT DISTINCT FROM ?
                """, Integer.class, shipmentId, type, handoverId);
        if (open == null || open == 0) {
            insert(shipmentId, handoverId, reporterId, role, type, description);
        }
    }

    private UUID insert(UUID shipmentId, UUID handoverId, UUID reporterId, String role, String type, String description) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO incident (id, shipment_id, handover_id, reported_by, reporter_role, type, description)
                VALUES (?,?,?,?,?,?,?)
                """, id, shipmentId, handoverId, reporterId, role, type,
                description == null ? null : description.strip());
        return id;
    }

    @Transactional(readOnly = true)
    public List<Incident> forShipment(UUID userId, UUID shipmentId, boolean staff) {
        if (!staff && delivery.relation(shipmentId, userId) == Relation.NONE) {
            throw ApiException.notFound("Shipment");
        }
        return jdbc.query("SELECT * FROM incident WHERE shipment_id = ? ORDER BY created_at DESC", rows(), shipmentId);
    }

    @Transactional(readOnly = true)
    public List<Incident> byStatus(String status) {
        if (!STATUSES.contains(status)) {
            throw ApiException.badRequest("Unknown status");
        }
        return jdbc.query("SELECT * FROM incident WHERE status = ? ORDER BY created_at LIMIT 200", rows(), status);
    }

    @Transactional
    public Incident update(UUID staffId, UUID id, String status, String resolution, boolean assignToMe) {
        if (!STATUSES.contains(status)) {
            throw ApiException.badRequest("Unknown status");
        }
        boolean closing = "RESOLVED".equals(status) || "REJECTED".equals(status);
        int n = jdbc.update("""
                UPDATE incident SET status = ?, resolution = COALESCE(?, resolution),
                       assigned_to = CASE WHEN ? THEN ? ELSE assigned_to END,
                       resolved_at = CASE WHEN ? THEN now() ELSE NULL END
                WHERE id = ?
                """, status, resolution, assignToMe, staffId, closing, id);
        if (n == 0) {
            throw ApiException.notFound("Incident");
        }
        audit.record(staffId, "INCIDENT_" + status, "INCIDENT", id, resolution);
        return get(id);
    }

    private Incident get(UUID id) {
        return jdbc.query("SELECT * FROM incident WHERE id = ?", rows(), id).stream().findFirst()
                .orElseThrow(() -> ApiException.notFound("Incident"));
    }

    private RowMapper<Incident> rows() {
        return (rs, i) -> {
            UUID id = rs.getObject("id", UUID.class);
            Timestamp resolved = rs.getTimestamp("resolved_at");
            List<String> photos = jdbc.queryForList("SELECT media_id FROM incident_photo WHERE incident_id = ?", UUID.class, id)
                    .stream().map(media::downloadUrl).toList();
            return new Incident(id, rs.getObject("shipment_id", UUID.class), rs.getObject("handover_id", UUID.class),
                    rs.getObject("reported_by", UUID.class), rs.getString("reporter_role"), rs.getString("type"),
                    rs.getString("description"), rs.getString("status"), rs.getString("resolution"),
                    rs.getObject("assigned_to", UUID.class), rs.getTimestamp("created_at").toInstant(),
                    resolved == null ? null : resolved.toInstant(), photos);
        };
    }

    /** Headline numbers for the support dashboard (read-only reporting across modules' tables). */
    @Transactional(readOnly = true)
    public Map<String, Object> stats() {
        Map<String, Object> out = new java.util.LinkedHashMap<>();
        Map<String, Long> byStatus = new java.util.LinkedHashMap<>();
        jdbc.query("SELECT status, count(*) FROM shipment GROUP BY status ORDER BY status",
                rs -> { byStatus.put(rs.getString(1), rs.getLong(2)); });
        out.put("shipmentsByStatus", byStatus);
        out.put("needsReplacement", count("SELECT count(*) FROM shipment WHERE needs_replacement"));
        out.put("openIncidents", count("SELECT count(*) FROM incident WHERE status IN ('OPEN','INVESTIGATING')"));
        out.put("pendingKyc", count("SELECT count(*) FROM kyc_verification WHERE status = 'PENDING_REVIEW'"));
        out.put("pendingPartners", count("SELECT count(*) FROM partner_profile WHERE approval_status = 'PENDING'"));
        out.put("pendingCancellationReviews", count("SELECT count(*) FROM cancellation WHERE status = 'PENDING_REVIEW'"));
        out.put("deliveredToday", count("SELECT count(*) FROM shipment WHERE delivered_at >= date_trunc('day', now())"));
        return out;
    }

    private long count(String sql) {
        Long n = jdbc.queryForObject(sql, Long.class);
        return n == null ? 0 : n;
    }
}
