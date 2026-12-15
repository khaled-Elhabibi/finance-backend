package com.finance.backend.transactions;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.springframework.data.jpa.domain.Specification;

/**
 * The transaction queries that take a {@link Specification} but need more than {@code JpaSpecificationExecutor}
 * offers: keyset paging ordered by an expression, and a total per currency. Implemented with the Criteria API in
 * {@link TransactionQueriesImpl}.
 */
public interface TransactionQueries {

    /**
     * Newest first by transaction date, then time of day (an unknown time sorts as midnight, see
     * {@link TransactionCursor#sortTime}), each with its category, among those matching {@code filter}. With a
     * cursor, only transactions strictly after it in that order. Items are not fetched here: a collection fetch can't
     * be limited in SQL, see {@link TransactionRepository#fetchItems}.
     */
    List<Transaction> findPage(Specification<Transaction> filter, TransactionCursor after, int limit);

    /** How many transactions match {@code filter} and what they add up to, per currency, ordered by code. */
    List<CurrencyTotal> totalsByCurrency(Specification<Transaction> filter);

    record CurrencyTotal(String currency, long count, BigDecimal amount) {
    }

    /**
     * How many transactions match {@code filter} and what they add up to, per day and currency, newest day first and
     * then by currency code. Days with no transactions are absent.
     */
    List<DayCurrencyTotal> totalsByDay(Specification<Transaction> filter);

    record DayCurrencyTotal(LocalDate date, String currency, long count, BigDecimal amount) {
    }
}
