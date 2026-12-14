package com.dropthepack.media.internal;

import java.util.Optional;

/** Where photo bytes live. The app uploads and downloads directly with pre-signed URLs. */
interface ObjectStorage {

    String presignPut(String key, String contentType, long sizeBytes);

    String presignGet(String key);

    /** Size of the stored object, or empty when it was never uploaded. */
    Optional<Long> sizeOf(String key);
}
