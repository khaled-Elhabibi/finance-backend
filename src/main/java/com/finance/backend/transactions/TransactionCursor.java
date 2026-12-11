package com.finance.backend.transactions;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Base64;
import java.util.UUID;

/** Position in the newest-first transaction list: the last transaction a page returned. */
public record TransactionCursor(LocalDate occurredOn, Instant createdAt, UUID id) {

    public String encode() {
        String raw = occurredOn + "|" + createdAt + "|" + id;
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    public static TransactionCursor decode(String token) {
        try {
            String[] parts = new String(Base64.getUrlDecoder().decode(token), StandardCharsets.UTF_8).split("\\|");
            if (parts.length != 3) {
                throw new IllegalArgumentException("expected 3 parts");
            }
            return new TransactionCursor(LocalDate.parse(parts[0]), Instant.parse(parts[1]), UUID.fromString(parts[2]));
        } catch (RuntimeException e) {
            throw new InvalidTransactionRequestException("Invalid page token.");
        }
    }
}
