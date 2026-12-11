package com.finance.backend.transactions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class TransactionCursorTest {

    @Test
    void roundTrips() {
        var cursor = new TransactionCursor(LocalDate.of(2026, 12, 11), Instant.parse("2026-12-11T10:00:00.123456Z"),
                UUID.randomUUID());
        assertThat(TransactionCursor.decode(cursor.encode())).isEqualTo(cursor);
    }

    @Test
    void rejectsGarbage() {
        assertThatThrownBy(() -> TransactionCursor.decode("not-a-token"))
                .isInstanceOf(InvalidTransactionRequestException.class);
    }
}
