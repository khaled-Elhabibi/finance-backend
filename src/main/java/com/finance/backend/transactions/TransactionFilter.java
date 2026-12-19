package com.finance.backend.transactions;

import java.util.Set;
import java.util.UUID;

/**
 * Which transactions to keep, shared by the list, the summary and the totals so they always agree. Every part must
 * match; a part that is open or empty doesn't restrict. Queries turn it into a filter with
 * {@link TransactionSpecifications#matching}.
 *
 * @param categoryIds any of these categories; empty for all of them
 */
public record TransactionFilter(DateRange dates, Set<UUID> categoryIds) {

    public TransactionFilter {
        categoryIds = Set.copyOf(categoryIds);
    }
}
