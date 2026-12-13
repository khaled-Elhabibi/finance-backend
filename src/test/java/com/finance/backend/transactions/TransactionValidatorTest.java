package com.finance.backend.transactions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.finance.backend.transactions.CreateTransactionRequest.Item;

class TransactionValidatorTest {

    private static final String CATEGORY = UUID.randomUUID().toString();
    private final TransactionValidator validator =
            new TransactionValidator(Clock.fixed(Instant.parse("2026-12-11T22:30:00Z"), ZoneOffset.UTC));

    private static CreateTransactionRequest request(String date, String merchant, String total, String currency,
            String category, String note, String receipt, List<Item> items) {
        return new CreateTransactionRequest(date, null, merchant, total, currency, category, note, receipt, items);
    }

    private static CreateTransactionRequest valid() {
        return request("2026-12-11", "  Bean There  ", "5", "egp", CATEGORY, "  ", null,
                List.of(new Item("Flat white", null, "3.00"), new Item("Croissant", "2.500", "0.75")));
    }

    private Map<String, String> errors(CreateTransactionRequest r) {
        try {
            validator.validate(r);
        } catch (TransactionValidationException e) {
            return e.fieldErrors();
        }
        throw new AssertionError("expected validation errors");
    }

    @Test
    void parsesAndNormalisesAValidRequest() {
        NewTransaction t = validator.validate(valid());

        assertThat(t.occurredOn()).isEqualTo(LocalDate.of(2026, 12, 11));
        assertThat(t.merchant()).isEqualTo("Bean There");
        assertThat(t.totalAmount()).isEqualTo(new BigDecimal("5.00"));
        assertThat(t.currency()).isEqualTo("EGP");
        assertThat(t.categoryId()).isEqualTo(UUID.fromString(CATEGORY));
        assertThat(t.note()).isNull();
        assertThat(t.receiptId()).isNull();
        assertThat(t.items()).extracting(NewTransaction.NewItem::quantity)
                .containsExactly(BigDecimal.ONE, new BigDecimal("2.500"));
        assertThat(t.items().get(1).unitPrice()).isEqualTo(new BigDecimal("0.75"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "0.00", "-1", "5.001", "1e3", "abc", "", "12345678901", "+5", "5."})
    void rejectsBadTotals(String total) {
        var r = request("2026-12-11", "Cafe", total, "EGP", CATEGORY, null, null, null);
        assertThat(errors(r)).containsEntry("totalAmount", TransactionValidator.AMOUNT_MESSAGE);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0.01", "5", "5.5", "9999999999.99"})
    void acceptsTotals(String total) {
        var r = request("2026-12-11", "Cafe", total, "EGP", CATEGORY, null, null, null);
        assertThat(validator.validate(r).totalAmount().scale()).isEqualTo(2);
    }

    @Test
    void dateMayBeTomorrowInUtcButNotLater() {
        assertThat(validator.validate(request("2026-12-12", "Cafe", "1", "EGP", CATEGORY, null, null, null))
                .occurredOn()).isEqualTo(LocalDate.of(2026, 12, 12));
        assertThat(errors(request("2026-12-13", "Cafe", "1", "EGP", CATEGORY, null, null, null)))
                .containsEntry("occurredOn", "Date can't be in the future.");
        assertThat(errors(request("12/11/2026", "Cafe", "1", "EGP", CATEGORY, null, null, null)))
                .containsEntry("occurredOn", "Enter a valid date.");
    }

    private CreateTransactionRequest withTime(String time) {
        return new CreateTransactionRequest("2026-12-11", time, "Cafe", "1", "EGP", CATEGORY, null, null, null);
    }

    @Test
    void timeIsOptional() {
        assertThat(validator.validate(withTime(null)).occurredTime()).isNull();
        assertThat(validator.validate(withTime("  ")).occurredTime()).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"00:00", "09:05", " 14:32 ", "23:59"})
    void acceptsTimes(String time) {
        assertThat(validator.validate(withTime(time)).occurredTime()).isEqualTo(LocalTime.parse(time.strip()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"24:00", "9:05", "14:60", "14:32:10", "2pm", "14.32"})
    void rejectsBadTimes(String time) {
        assertThat(errors(withTime(time))).containsEntry("occurredTime", "Enter a valid time.");
    }

    @Test
    void collectsEveryProblemAtOnce() {
        var r = request(null, " ", null, "XYZ", "food", "x".repeat(501), "nope",
                List.of(new Item(" ", "0", "-2")));

        assertThat(errors(r)).containsOnlyKeys("occurredOn", "merchant", "totalAmount", "currency", "categoryId",
                "note", "receiptId", "items[0].name", "items[0].quantity", "items[0].unitPrice");
    }

    @Test
    void limitsLengthsInCharactersNotBytes() {
        String hundredEmoji = "☕".repeat(100);
        var ok = request("2026-12-11", hundredEmoji, "1", "EGP", CATEGORY, null, null, null);
        assertThat(validator.validate(ok).merchant()).isEqualTo(hundredEmoji);

        var tooLong = request("2026-12-11", hundredEmoji + "☕", "1", "EGP", CATEGORY, null, null, null);
        assertThat(errors(tooLong)).containsEntry("merchant", "Use 100 characters or fewer.");
    }

    @Test
    void rejectsMoreThan100Items() {
        List<Item> items = new ArrayList<>(Collections.nCopies(101, new Item("Tea", "1", "1")));
        assertThat(errors(request("2026-12-11", "Cafe", "1", "EGP", CATEGORY, null, null, items)))
                .containsEntry("items", "Use 100 items or fewer.");
    }

    @Test
    void validationExceptionIsUsedForEmptyBody() {
        assertThatThrownBy(() -> validator.validate(request(null, null, null, null, null, null, null, null)))
                .isInstanceOf(TransactionValidationException.class);
    }
}
