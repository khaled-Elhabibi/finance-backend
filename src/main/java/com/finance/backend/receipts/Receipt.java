package com.finance.backend.receipts;

import java.time.Instant;
import java.util.UUID;

/** A saved receipt: its details in the database and where its image is stored. */
public record Receipt(UUID id, String objectKey, String fileName, String contentType, long sizeBytes, Instant uploadedAt) {
}
