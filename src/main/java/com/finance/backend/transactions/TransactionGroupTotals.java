package com.finance.backend.transactions;

import java.time.LocalDate;
import java.util.List;

/**
 * What was spent per week (Saturday to Friday) and, inside each week, per day, newest first. Amounts are in
 * {@code currency} (the default currency) only; transactions in other currencies are counted in {@code otherCount} but
 * never added in, as in {@link TransactionSummary}. A week cut by the requested range has its {@code start} /
 * {@code end} clipped to the range. Weeks and days with no transactions are absent.
 */
public record TransactionGroupTotals(String currency, List<Week> weeks) {

    public record Week(LocalDate start, LocalDate end, String amount, long count, long otherCount, List<Day> days) {
    }

    public record Day(LocalDate date, String amount, long count, long otherCount) {
    }
}
