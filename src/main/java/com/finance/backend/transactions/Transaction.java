package com.finance.backend.transactions;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** A saved transaction, as stored. Money is exact ({@code BigDecimal}, scale 2). */
public record Transaction(UUID id, LocalDate occurredOn, String merchant, BigDecimal totalAmount, String currency,
        UUID categoryId, String note, UUID receiptId, String source, Instant createdAt, Instant updatedAt) {
}
