package com.dropthepack.media.internal;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.http.MediaTypeFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Serves the signed URLs issued by {@link LocalObjectStorage}. Only active in local storage mode. */
@RestController
@RequestMapping("/api/v1/media/local")
@ConditionalOnProperty(name = "dtp.integrations.storage", havingValue = "local", matchIfMissing = true)
class LocalMediaController {

    private static final long MAX = MediaService.MAX_BYTES;
    private final LocalObjectStorage storage;

    LocalMediaController(LocalObjectStorage storage) {
        this.storage = storage;
    }

    @PutMapping("/{token}")
    ResponseEntity<Void> put(@PathVariable String token, InputStream body) throws IOException {
        var key = storage.verify(token, "PUT");
        if (key.isEmpty()) {
            return ResponseEntity.status(403).build();
        }
        Path target = storage.resolve(key.get());
        Files.createDirectories(target.getParent());
        Path tmp = Files.createTempFile(target.getParent(), "up", ".part");
        long written;
        try (InputStream limited = body) {
            written = Files.copy(limited, tmp, StandardCopyOption.REPLACE_EXISTING);
        }
        if (written <= 0 || written > MAX) {
            Files.deleteIfExists(tmp);
            return ResponseEntity.status(413).build();
        }
        Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        return ResponseEntity.ok().build();
    }

    @GetMapping("/{token}")
    ResponseEntity<Resource> get(@PathVariable String token) {
        var key = storage.verify(token, "GET");
        if (key.isEmpty()) {
            return ResponseEntity.status(403).build();
        }
        Path file = storage.resolve(key.get());
        if (!Files.exists(file)) {
            return ResponseEntity.notFound().build();
        }
        MediaType type = MediaTypeFactory.getMediaType(file.getFileName().toString()).orElse(MediaType.APPLICATION_OCTET_STREAM);
        return ResponseEntity.ok().contentType(type).header("Cache-Control", "private, max-age=600")
                .body(new FileSystemResource(file));
    }
}
