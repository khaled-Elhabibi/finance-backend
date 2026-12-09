package com.finance.backend.receipts;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;

class ReceiptCursorTest {

    @Test
    void encodeThenDecodeRoundTrips() {
        var cursor = new ReceiptCursor(Instant.parse("2026-12-09T14:32:10.123456Z"), UUID.randomUUID());

        assertThat(ReceiptCursor.decode(cursor.encode())).isEqualTo(cursor);
    }

    @Test
    void tokenIsUrlSafeWithoutPadding() {
        var token = new ReceiptCursor(Instant.parse("2026-12-09T14:32:10Z"), UUID.randomUUID()).encode();

        assertThat(token).doesNotContain("=", "+", "/");
    }

    @ParameterizedTest
    @ValueSource(strings = {"not-a-token", "", "!!!"})
    void rejectsMalformedTokens(String token) {
        assertThatThrownBy(() -> ReceiptCursor.decode(token))
                .isInstanceOf(InvalidReceiptException.class)
                .hasMessage("Invalid page token.");
    }

    @Test
    void rejectsWellEncodedGarbage() {
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString("x|y".getBytes(StandardCharsets.UTF_8));

        assertThatThrownBy(() -> ReceiptCursor.decode(token))
                .isInstanceOf(InvalidReceiptException.class)
                .hasMessage("Invalid page token.");
    }
}
