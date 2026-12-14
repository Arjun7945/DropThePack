package com.dropthepack.shared.audit;

import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Append-only record of every staff action (KYC decisions, approvals, reviews, adjustments). */
@Component
public class AdminAudit {

    private final JdbcTemplate jdbc;

    public AdminAudit(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void record(UUID adminId, String action, String targetType, UUID targetId, String detail) {
        jdbc.update("INSERT INTO admin_audit_log (admin_id, action, target_type, target_id, detail) VALUES (?,?,?,?,?)",
                adminId, action, targetType, targetId, detail == null ? null : detail.substring(0, Math.min(1000, detail.length())));
    }
}
