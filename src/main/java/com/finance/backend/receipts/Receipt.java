package com.finance.backend.receipts;

import java.time.Instant;
import java.util.UUID;

/**
 * A saved receipt: its details in the database and where its image is stored.
 * {@code name} is null until the user renames it; {@code updatedAt} is set by a rename or a photo replacement,
 * {@code imageReplacedAt} only by a photo replacement.
 */
public record Receipt(UUID id, String objectKey, String fileName, String contentType, long sizeBytes, Instant uploadedAt,
        String name, Instant updatedAt, Instant imageReplacedAt) {

    /** A receipt as first uploaded: no name and no changes yet. */
    public Receipt(UUID id, String objectKey, String fileName, String contentType, long sizeBytes, Instant uploadedAt) {
        this(id, objectKey, fileName, contentType, sizeBytes, uploadedAt, null, null, null);
    }
}
