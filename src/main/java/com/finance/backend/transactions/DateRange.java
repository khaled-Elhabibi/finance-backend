package com.finance.backend.transactions;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;

/**
 * An optional, inclusive range on the transaction date: either end may be missing, and is then open. Queries turn it
 * into a filter with {@link TransactionSpecifications#matching}.
 */
public record DateRange(LocalDate from, LocalDate to) {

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
}
