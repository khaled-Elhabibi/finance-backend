package com.finance.backend.transactions;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Base64;
import java.util.UUID;

/**
 * Position in the newest-first transaction list: the last transaction a page returned. {@code sortTime} is its time of
 * day, or midnight when it has none, the same key the list is ordered by.
 */
public record TransactionCursor(LocalDate occurredOn, LocalTime sortTime, Instant createdAt, UUID id) {

    static TransactionCursor after(Transaction t) {
        return new TransactionCursor(t.getOccurredOn(), sortTime(t.getOccurredTime()), t.getCreatedAt(), t.getId());
    }

    /** An unknown time sorts as midnight, the end of its day in the newest-first list. */
    static LocalTime sortTime(LocalTime occurredTime) {
        return occurredTime == null ? LocalTime.MIDNIGHT : occurredTime;
    }

    public String encode() {
        String raw = occurredOn + "|" + sortTime + "|" + createdAt + "|" + id;
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    public static TransactionCursor decode(String token) {
        try {
            String[] parts = new String(Base64.getUrlDecoder().decode(token), StandardCharsets.UTF_8).split("\\|");
            if (parts.length != 4) {
                throw new IllegalArgumentException("expected 4 parts");
            }
            return new TransactionCursor(LocalDate.parse(parts[0]), LocalTime.parse(parts[1]),
                    Instant.parse(parts[2]), UUID.fromString(parts[3]));
        } catch (RuntimeException e) {
            throw new InvalidTransactionRequestException("Invalid page token.");
        }
    }
}
