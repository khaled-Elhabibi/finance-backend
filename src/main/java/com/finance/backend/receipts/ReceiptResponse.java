package com.finance.backend.receipts;

import java.time.Instant;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonInclude;

/** {@code name} is the user's name for the receipt, or the original file name until it is renamed. */
public record ReceiptResponse(UUID id, String name, String fileName, String contentType, long size, Instant uploadedAt,
        @JsonInclude(JsonInclude.Include.NON_NULL) Instant updatedAt,
        @JsonInclude(JsonInclude.Include.NON_NULL) Instant imageReplacedAt) {

    /** A receipt that was never renamed or changed. */
    public ReceiptResponse(UUID id, String fileName, String contentType, long size, Instant uploadedAt) {
        this(id, fileName, fileName, contentType, size, uploadedAt, null, null);
    }

    static ReceiptResponse of(Receipt r) {
        return new ReceiptResponse(r.id(), r.name() != null ? r.name() : r.fileName(), r.fileName(), r.contentType(),
                r.sizeBytes(), r.uploadedAt(), r.updatedAt(), r.imageReplacedAt());
    }
}
