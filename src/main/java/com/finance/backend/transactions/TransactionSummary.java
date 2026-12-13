package com.finance.backend.transactions;

import java.time.LocalDate;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * The total spent in a period, in the default currency only. Transactions in other currencies are counted in
 * {@code otherCurrencies} (ordered by code) but never added in. {@code from} / {@code to} are absent when open.
 */
public record TransactionSummary(@JsonInclude(JsonInclude.Include.NON_NULL) LocalDate from,
        @JsonInclude(JsonInclude.Include.NON_NULL) LocalDate to, String currency, String amount, long count,
        List<CurrencyCount> otherCurrencies) {

    public record CurrencyCount(String currency, long count) {
    }
}
