package com.finance.backend.receipts;

import java.time.Instant;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * {@code name} is the user's name for the receipt, or the original file name until it is renamed.
 * {@code transaction} is present once the receipt is logged as a transaction.
 */
public record ReceiptResponse(UUID id, String name, String fileName, String contentType, long size, Instant uploadedAt,
        @JsonInclude(JsonInclude.Include.NON_NULL) Instant updatedAt,
        @JsonInclude(JsonInclude.Include.NON_NULL) Instant imageReplacedAt,
        @JsonInclude(JsonInclude.Include.NON_NULL) Transaction transaction) {

    /** Money as a string ({@code "5.00"}), like the transactions API. */
    public record Transaction(UUID id, String totalAmount, String currency) {

        static Transaction of(com.finance.backend.transactions.Transaction t) {
            return t == null ? null
                    : new Transaction(t.getId(), t.getTotalAmount().setScale(2).toPlainString(), t.getCurrency());
        }
    }

    /** A receipt not logged as a transaction. */
    public ReceiptResponse(UUID id, String name, String fileName, String contentType, long size, Instant uploadedAt,
            Instant updatedAt, Instant imageReplacedAt) {
        this(id, name, fileName, contentType, size, uploadedAt, updatedAt, imageReplacedAt, null);
    }

    /** A receipt that was never renamed, changed or logged. */
    public ReceiptResponse(UUID id, String fileName, String contentType, long size, Instant uploadedAt) {
        this(id, fileName, fileName, contentType, size, uploadedAt, null, null, null);
    }

    static ReceiptResponse of(Receipt r) {
        return new ReceiptResponse(r.getId(), r.getName() != null ? r.getName() : r.getFileName(), r.getFileName(),
                r.getContentType(), r.getSizeBytes(), r.getUploadedAt(), r.getUpdatedAt(), r.getImageReplacedAt(),
                Transaction.of(r.getTransaction()));
    }
}
