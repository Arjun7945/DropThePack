package com.dropthepack.notification.internal;

import com.dropthepack.messaging.PushMessage;
import com.dropthepack.messaging.PushSender;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/**
 * Writes a notification to the user's inbox, pushes it to their phones, and sends it to any open app
 * session over WebSocket. Push data holds only ids and the screen to open, never personal details.
 */
@Component
class Notifier {

    private static final Logger log = LoggerFactory.getLogger(Notifier.class);

    private final JdbcTemplate jdbc;
    private final PushSender push;
    private final SimpMessagingTemplate broker;
    private final ObjectMapper mapper;

    Notifier(JdbcTemplate jdbc, PushSender push, SimpMessagingTemplate broker, ObjectMapper mapper) {
        this.jdbc = jdbc;
        this.push = push;
        this.broker = broker;
        this.mapper = mapper;
    }

    void send(UUID userId, String template, String title, String body, UUID shipmentId, String screen, boolean urgent) {
        send(userId, template, title, body, shipmentId, screen, urgent, Map.of());
    }

    void send(UUID userId, String template, String title, String body, UUID shipmentId, String screen, boolean urgent,
              Map<String, String> extra) {
        if (userId == null) {
            return;
        }
        Map<String, String> data = new HashMap<>(extra);
        data.put("template", template);
        data.put("screen", screen);
        if (shipmentId != null) {
            data.put("shipmentId", shipmentId.toString());
        }
        UUID id = UUID.randomUUID();
        data.put("notificationId", id.toString());
        List<String> tokens = jdbc.queryForList("SELECT fcm_token FROM user_device WHERE user_id = ?", String.class, userId);
        String status = "NO_DEVICE";
        if (!tokens.isEmpty()) {
            try {
                PushSender.PushResult r = push.send(tokens, new PushMessage(title, body, data, urgent));
                status = r.delivered() > 0 ? "SENT" : "FAILED";
                for (String bad : r.invalidTokens()) {
                    jdbc.update("DELETE FROM user_device WHERE fcm_token = ?", bad);
                }
            } catch (RuntimeException e) {
                log.warn("Push to {} failed: {}", userId, e.getMessage());
                status = "FAILED";
            }
        }
        jdbc.update("""
                INSERT INTO notification (id, user_id, template, title, body, shipment_id, data, push_status)
                VALUES (?,?,?,?,?,?,?::jsonb,?)
                """, id, userId, template, truncate(title, 120), truncate(body, 400), shipmentId,
                mapper.writeValueAsString(data), status);
        broker.convertAndSendToUser(userId.toString(), "/queue/notifications",
                (Object) Map.of("id", id.toString(), "title", title, "body", body, "data", data));
    }

    private static String truncate(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }
}
