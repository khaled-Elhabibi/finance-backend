package com.finance.backend.transactions;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;

/**
 * An optional, inclusive range on the transaction date. A missing end is open: {@link #fromOrMin()} and
 * {@link #toOrMax()} give dates outside any real transaction, so queries never need nullable parameters (Postgres
 * can't infer their type).
 */
public record DateRange(LocalDate from, LocalDate to) {

    static final LocalDate MIN = LocalDate.of(1, 1, 1);
    static final LocalDate MAX = LocalDate.of(9999, 12, 31);

    public static final DateRange ALL = new DateRange(null, null);

    /** From the {@code from} / {@code to} query parameters, each optional and {@code YYYY-MM-DD}. */
    public static DateRange parse(String from, String to) {
        LocalDate start = parseDate(from);
        LocalDate end = parseDate(to);
        if (start != null && end != null && start.isAfter(end)) {
            throw new InvalidTransactionRequestException("The start date must be on or before the end date.");
        }
        return new DateRange(start, end);
    }

    private static LocalDate parseDate(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(value.trim());
        } catch (DateTimeParseException e) {
            throw new InvalidTransactionRequestException("Dates must look like 2026-12-31.");
        }
    }

    public LocalDate fromOrMin() {
        return from == null ? MIN : from;
    }

    public LocalDate toOrMax() {
        return to == null ? MAX : to;
    }
}
