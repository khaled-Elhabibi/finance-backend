package com.finance.backend.receipts;

import java.time.Instant;
import java.util.UUID;

public record ReceiptResponse(UUID id, String fileName, String contentType, long size, Instant uploadedAt) {
}
