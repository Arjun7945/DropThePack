package com.dropthepack.media.internal;

import com.dropthepack.media.MediaPurpose;
import com.dropthepack.shared.geo.LatLng;
import com.dropthepack.shared.security.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.Instant;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Upload flow: 1) POST /upload-url, 2) app PUTs the bytes to uploadUrl with the same Content-Type,
 * 3) POST /{id}/complete. The media id is then attached to a shipment, handover or KYC request.
 */
@RestController
@RequestMapping("/api/v1/media")
class MediaController {

    private final MediaService media;

    MediaController(MediaService media) {
        this.media = media;
    }

    @PostMapping("/upload-url")
    MediaService.UploadTicket uploadUrl(@Valid @RequestBody UploadRequest req) {
        return media.createUpload(CurrentUser.id(), req.purpose(), req.contentType(), req.sizeBytes(),
                req.capturedAt(), req.capturedAtPoint());
    }

    @PostMapping("/{id}/complete")
    void complete(@PathVariable UUID id) {
        media.complete(CurrentUser.id(), id);
    }

    @GetMapping("/{id}/url")
    UrlResponse url(@PathVariable UUID id) {
        return new UrlResponse(media.ownerDownloadUrl(CurrentUser.id(), id));
    }

    record UploadRequest(@NotNull MediaPurpose purpose, @NotBlank String contentType, @Positive int sizeBytes,
                         Instant capturedAt, @Valid LatLng capturedAtPoint) {}

    record UrlResponse(String url) {}
}
