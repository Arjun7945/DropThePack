package com.dropthepack.media.internal;

import com.dropthepack.media.MediaFacade;
import com.dropthepack.media.MediaPurpose;
import com.dropthepack.shared.geo.Geo;
import com.dropthepack.shared.geo.LatLng;
import com.dropthepack.shared.web.ApiException;
import com.dropthepack.shared.web.ErrorCode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class MediaService implements MediaFacade {

    static final Set<String> ALLOWED_TYPES = Set.of("image/jpeg", "image/png", "image/webp");
    static final int MAX_BYTES = 10 * 1024 * 1024;
    private static final Map<String, String> EXT = Map.of("image/jpeg", "jpg", "image/png", "png", "image/webp", "webp");

    private final MediaAssetRepository repo;
    private final ObjectStorage storage;

    MediaService(MediaAssetRepository repo, ObjectStorage storage) {
        this.repo = repo;
        this.storage = storage;
    }

    @Transactional
    UploadTicket createUpload(UUID ownerId, MediaPurpose purpose, String contentType, int sizeBytes,
                              Instant capturedAt, LatLng capturedAtPoint) {
        if (!ALLOWED_TYPES.contains(contentType)) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "Only JPEG, PNG or WebP photos are accepted");
        }
        if (sizeBytes <= 0 || sizeBytes > MAX_BYTES) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "Photos must be under 10 MB");
        }
        String key = "%s/%s/%s/%s.%s".formatted(purpose.name().toLowerCase(), LocalDate.now(), ownerId, UUID.randomUUID(),
                EXT.get(contentType));
        MediaAsset asset = repo.save(new MediaAsset(ownerId, purpose, key, contentType, sizeBytes, capturedAt,
                capturedAtPoint == null ? null : Geo.point(capturedAtPoint)));
        return new UploadTicket(asset.getId(), storage.presignPut(key, contentType, sizeBytes), contentType);
    }

    @Transactional
    void complete(UUID ownerId, UUID mediaId) {
        MediaAsset asset = repo.findById(mediaId).orElseThrow(() -> ApiException.notFound("Photo"));
        if (!asset.getOwnerId().equals(ownerId)) {
            throw ApiException.forbidden("Not your photo");
        }
        if (asset.getStatus() == MediaAsset.Status.UPLOADED) {
            return;
        }
        long size = storage.sizeOf(asset.getStorageKey())
                .orElseThrow(() -> new ApiException(ErrorCode.PHOTO_REQUIRED, "The photo has not been uploaded yet"));
        if (size <= 0 || size > MAX_BYTES) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "Uploaded photo is empty or too large");
        }
        asset.markUploaded();
    }

    @Transactional(readOnly = true)
    String ownerDownloadUrl(UUID ownerId, UUID mediaId) {
        MediaAsset asset = repo.findById(mediaId).orElseThrow(() -> ApiException.notFound("Photo"));
        if (!asset.getOwnerId().equals(ownerId)) {
            throw ApiException.forbidden("Not your photo");
        }
        return storage.presignGet(asset.getStorageKey());
    }

    @Override
    @Transactional(readOnly = true)
    public void requireUploaded(UUID mediaId, UUID ownerId, MediaPurpose... allowed) {
        MediaAsset asset = repo.findById(mediaId).orElseThrow(() -> new ApiException(ErrorCode.PHOTO_REQUIRED, "Photo not found"));
        if (!asset.getOwnerId().equals(ownerId)) {
            throw ApiException.forbidden("This photo belongs to someone else");
        }
        if (asset.getStatus() != MediaAsset.Status.UPLOADED) {
            throw new ApiException(ErrorCode.PHOTO_REQUIRED, "The photo upload has not finished");
        }
        if (allowed.length > 0 && Arrays.stream(allowed).noneMatch(p -> p == asset.getPurpose())) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "This photo was taken for a different step");
        }
    }

    @Override
    @Transactional(readOnly = true)
    public String downloadUrl(UUID mediaId) {
        return repo.findById(mediaId).map(a -> storage.presignGet(a.getStorageKey())).orElse(null);
    }

    record UploadTicket(UUID mediaId, String uploadUrl, String contentType) {}
}
