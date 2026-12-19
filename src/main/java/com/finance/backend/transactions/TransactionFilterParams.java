package com.finance.backend.transactions;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * The filter query parameters of the transaction endpoints, as sent: {@code from} / {@code to} (inclusive,
 * {@code YYYY-MM-DD}) and {@code categoryId}, repeated to match any of several categories. All optional.
 */
public record TransactionFilterParams(String from, String to, List<String> categoryId) {

    /** The parsed filter; a {@code 400} for a bad date, a reversed range or a malformed category id. */
    TransactionFilter toFilter() {
        return new TransactionFilter(DateRange.parse(from, to), parseCategories(categoryId));
    }

    private static Set<UUID> parseCategories(List<String> values) {
        Set<UUID> ids = new HashSet<>();
        if (values == null) {
            return ids;
        }
        for (String value : values) {
            if (value == null || value.isBlank()) {
                continue;
            }
            try {
                ids.add(UUID.fromString(value.strip()));
            } catch (IllegalArgumentException e) {
                throw new InvalidTransactionRequestException("Unknown category.");
            }
        }
        return ids;
    }
}
