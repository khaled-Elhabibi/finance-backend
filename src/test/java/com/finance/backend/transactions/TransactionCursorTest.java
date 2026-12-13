package com.finance.backend.transactions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class TransactionCursorTest {

    @Test
    void roundTrips() {
        var cursor = new TransactionCursor(LocalDate.of(2026, 12, 11), LocalTime.of(14, 32), Instant.parse("2026-12-11T10:00:00.123456Z"),
                UUID.randomUUID());
        assertThat(TransactionCursor.decode(cursor.encode())).isEqualTo(cursor);
    }

    @Test
    void unknownTimeSortsAsMidnight() {
        assertThat(TransactionCursor.sortTime(null)).isEqualTo(LocalTime.MIDNIGHT);
        assertThat(TransactionCursor.sortTime(LocalTime.of(9, 5))).isEqualTo(LocalTime.of(9, 5));
    }

    @Test
    void rejectsGarbage() {
        assertThatThrownBy(() -> TransactionCursor.decode("not-a-token"))
                .isInstanceOf(InvalidTransactionRequestException.class);
    }
}
