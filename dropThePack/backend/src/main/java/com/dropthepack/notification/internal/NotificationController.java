package com.dropthepack.notification.internal;

import com.dropthepack.shared.security.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/** Device registration for push, and the notification inbox. */
@RestController
class NotificationController {

    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;

    NotificationController(JdbcTemplate jdbc, ObjectMapper mapper) {
        this.jdbc = jdbc;
        this.mapper = mapper;
    }

    record DeviceRequest(@NotBlank @Size(max = 4096) String fcmToken,
                         @NotBlank @Pattern(regexp = "ANDROID|IOS|WEB") String platform,
                         @Size(max = 20) String appVersion) {}

    record TokenRequest(@NotBlank String fcmToken) {}

    record Item(UUID id, String template, String title, String body, UUID shipmentId, Map<String, String> data,
                Instant readAt, Instant createdAt) {}

    record Inbox(List<Item> items, int unread) {}

    /** A token moves to the latest user who signs in on that phone. */
    @PutMapping("/api/v1/devices")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void register(@Valid @RequestBody DeviceRequest req) {
        jdbc.update("""
                INSERT INTO user_device (user_id, fcm_token, platform, app_version) VALUES (?,?,?,?)
                ON CONFLICT (fcm_token) DO UPDATE SET user_id = EXCLUDED.user_id, platform = EXCLUDED.platform,
                    app_version = EXCLUDED.app_version, last_seen_at = now()
                """, CurrentUser.id(), req.fcmToken(), req.platform(), req.appVersion());
    }

    @DeleteMapping("/api/v1/devices")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unregister(@Valid @RequestBody TokenRequest req) {
        jdbc.update("DELETE FROM user_device WHERE user_id = ? AND fcm_token = ?", CurrentUser.id(), req.fcmToken());
    }

    @GetMapping("/api/v1/notifications")
    public Inbox inbox(@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "30") int size) {
        UUID me = CurrentUser.id();
        int limit = Math.min(100, Math.max(1, size));
        List<Item> items = jdbc.query("""
                SELECT id, template, title, body, shipment_id, data::text AS data, read_at, created_at
                FROM notification WHERE user_id = ? ORDER BY created_at DESC LIMIT ? OFFSET ?
                """, (rs, i) -> {
            Timestamp read = rs.getTimestamp("read_at");
            return new Item(rs.getObject("id", UUID.class), rs.getString("template"), rs.getString("title"),
                    rs.getString("body"), rs.getObject("shipment_id", UUID.class),
                    mapper.readValue(rs.getString("data"), new TypeReference<Map<String, String>>() {}),
                    read == null ? null : read.toInstant(), rs.getTimestamp("created_at").toInstant());
        }, me, limit, Math.max(0, page) * limit);
        Integer unread = jdbc.queryForObject("SELECT count(*) FROM notification WHERE user_id = ? AND read_at IS NULL",
                Integer.class, me);
        return new Inbox(items, unread == null ? 0 : unread);
    }

    @PostMapping("/api/v1/notifications/{id}/read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void read(@PathVariable UUID id) {
        jdbc.update("UPDATE notification SET read_at = now() WHERE id = ? AND user_id = ? AND read_at IS NULL", id, CurrentUser.id());
    }

    @PostMapping("/api/v1/notifications/read-all")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void readAll() {
        jdbc.update("UPDATE notification SET read_at = now() WHERE user_id = ? AND read_at IS NULL", CurrentUser.id());
    }
}
