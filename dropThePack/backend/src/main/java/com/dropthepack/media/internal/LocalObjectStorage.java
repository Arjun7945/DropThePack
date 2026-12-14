package com.dropthepack.media.internal;

import com.dropthepack.shared.config.DtpProperties;
import com.dropthepack.shared.crypto.Hasher;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.Base64;
import java.util.Optional;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Development storage on local disk. URLs point back to this server and are signed with HMAC,
 * so they behave like S3 pre-signed URLs (expiring, bound to one key and one method).
 */
@Component
@ConditionalOnProperty(name = "dtp.integrations.storage", havingValue = "local", matchIfMissing = true)
class LocalObjectStorage implements ObjectStorage {

    private final Path root;
    private final Hasher hasher;
    private final DtpProperties props;
    private final Clock clock;

    LocalObjectStorage(DtpProperties props, Hasher hasher, Clock clock) throws IOException {
        this.root = Path.of(props.storage().localDir()).toAbsolutePath().normalize();
        Files.createDirectories(root);
        this.hasher = hasher;
        this.props = props;
        this.clock = clock;
    }

    @Override
    public String presignPut(String key, String contentType, long sizeBytes) {
        return url(key, "PUT");
    }

    @Override
    public String presignGet(String key) {
        return url(key, "GET");
    }

    @Override
    public Optional<Long> sizeOf(String key) {
        Path p = resolve(key);
        try {
            return Files.exists(p) ? Optional.of(Files.size(p)) : Optional.empty();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Returns the key if the token is valid for this method and not expired. */
    Optional<String> verify(String token, String method) {
        int dot = token.lastIndexOf('.');
        if (dot < 0) {
            return Optional.empty();
        }
        String payload = token.substring(0, dot);
        String sig = token.substring(dot + 1);
        if (!hasher.matches("media-url", payload, sig)) {
            return Optional.empty();
        }
        String decoded = new String(Base64.getUrlDecoder().decode(payload), StandardCharsets.UTF_8);
        String[] parts = decoded.split("\\|");
        if (parts.length != 3 || !parts[2].equals(method)
                || Long.parseLong(parts[1]) < clock.instant().getEpochSecond()) {
            return Optional.empty();
        }
        return Optional.of(parts[0]);
    }

    Path resolve(String key) {
        Path p = root.resolve(key).normalize();
        if (!p.startsWith(root)) {
            throw new IllegalArgumentException("Invalid key");
        }
        return p;
    }

    private String url(String key, String method) {
        long exp = clock.instant().plus(props.storage().urlTtl()).getEpochSecond();
        String payload = Hasher.base64Url((key + "|" + exp + "|" + method).getBytes(StandardCharsets.UTF_8));
        return props.publicBaseUrl() + "/api/v1/media/local/" + payload + "." + hasher.hmac("media-url", payload);
    }
}
