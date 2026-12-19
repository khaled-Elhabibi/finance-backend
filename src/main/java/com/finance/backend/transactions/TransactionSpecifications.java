package com.finance.backend.transactions;

import java.time.LocalDate;
import java.util.Set;
import java.util.UUID;

import org.springframework.data.jpa.domain.Specification;

/**
 * Filters on transactions, combined with {@link Specification#and}. Each one leaves the query unrestricted (a
 * {@code null} predicate) when its value is absent, so callers chain them all without checking which are set. Spring
 * Data refuses a {@code null} {@link Specification} itself in {@code and(...)}, hence a null predicate instead. A new
 * filter (amount, account) is one more field in {@link TransactionFilter}, one more method here and one more
 * {@code and(...)} in {@link #matching}.
 */
public final class TransactionSpecifications {

    private TransactionSpecifications() {
    }

    /** Every filter of the request, combined. */
    public static Specification<Transaction> matching(TransactionFilter filter) {
        return dateFrom(filter.dates().from())
                .and(dateTo(filter.dates().to()))
                .and(categoryIn(filter.categoryIds()));
    }

    /** Dated on or after {@code from}; no restriction when {@code from} is null. */
    public static Specification<Transaction> dateFrom(LocalDate from) {
        return (root, query, cb) -> from == null ? null
                : cb.greaterThanOrEqualTo(root.<LocalDate>get("occurredOn"), from);
    }

    /** Dated on or before {@code to}; no restriction when {@code to} is null. */
    public static Specification<Transaction> dateTo(LocalDate to) {
        return (root, query, cb) -> to == null ? null : cb.lessThanOrEqualTo(root.<LocalDate>get("occurredOn"), to);
    }

    /** In any of these categories, archived or not; no restriction when there are none. */
    public static Specification<Transaction> categoryIn(Set<UUID> ids) {
        return (root, query, cb) -> ids.isEmpty() ? null : root.get("category").<UUID>get("id").in(ids);
    }
}
