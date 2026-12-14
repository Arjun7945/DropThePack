package com.dropthepack.media;

import java.util.UUID;

/** What other modules may do with media. Access control for viewing is the caller's job. */
public interface MediaFacade {

    /** Fails unless the asset exists, is uploaded, belongs to {@code ownerId} and has one of the purposes. */
    void requireUploaded(UUID mediaId, UUID ownerId, MediaPurpose... allowed);

    /** A short-lived download URL. Call only after checking the viewer may see the photo. */
    String downloadUrl(UUID mediaId);
}
