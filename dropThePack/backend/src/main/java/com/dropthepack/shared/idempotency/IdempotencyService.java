package com.dropthepack.shared.idempotency;

import com.dropthepack.shared.web.ApiException;
import com.dropthepack.shared.web.ErrorCode;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

/**
 * Makes a write endpoint safe to retry: the first successful response for (user, key, operation)
 * is stored and replayed for any retry carrying the same Idempotency-Key header.
 */
@Service
public class IdempotencyService {

    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;

    public IdempotencyService(JdbcTemplate jdbc, ObjectMapper mapper) {
        this.jdbc = jdbc;
        this.mapper = mapper;
    }

    /**
     * Runs {@code action} inside the caller's transaction unless a stored result exists. The key row is
     * claimed first, so a concurrent retry with the same key waits on it and then replays the result
     * instead of running the action twice.
     */
    @Transactional(propagation = Propagation.REQUIRED)
    public <T> T execute(UUID userId, String key, String operation, Class<T> type, Supplier<T> action) {
        if (key == null || key.isBlank()) {
            return action.get();
        }
        String k = key.length() > 80 ? key.substring(0, 80) : key;
        int claimed = jdbc.update("""
                INSERT INTO idempotency_record (user_id, idem_key, operation, response_body)
                VALUES (?,?,?,NULL) ON CONFLICT DO NOTHING
                """, userId, k, operation);
        if (claimed == 0) {
            return find(userId, k, operation, type).orElseThrow(() ->
                    new ApiException(ErrorCode.CONFLICT, "The same request is still being processed"));
        }
        T result = action.get();
        jdbc.update("UPDATE idempotency_record SET response_body = ? WHERE user_id = ? AND idem_key = ? AND operation = ?",
                mapper.writeValueAsString(result), userId, k, operation);
        return result;
    }

    private <T> Optional<T> find(UUID userId, String key, String operation, Class<T> type) {
        return jdbc.query("SELECT response_body FROM idempotency_record WHERE user_id=? AND idem_key=? AND operation=?",
                        (rs, i) -> rs.getString(1), userId, key, operation)
                .stream().filter(java.util.Objects::nonNull).findFirst().map(json -> mapper.readValue(json, type));
    }
}
