package com.finance.backend.transactions;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.finance.backend.transactions.TransactionQueries.DayCurrencyTotal;

/**
 * Rolls per-day totals up into weeks. The week total is the sum of its days, so the two can never disagree. Pure: no
 * database, so the week boundaries are tested on their own.
 */
final class WeekGrouping {

    /** FIN-30: a week runs Saturday to Friday. One constant, so it can become a setting later. */
    static final DayOfWeek WEEK_START = DayOfWeek.SATURDAY;

    private WeekGrouping() {
    }

    static LocalDate weekStart(LocalDate date) {
        return date.with(TemporalAdjusters.previousOrSame(WEEK_START));
    }

    /**
     * @param rows per day and currency, newest day first (as {@link TransactionQueries#totalsByDay} returns them)
     * @param range the requested range; a week sticking out of it is clipped to it
     */
    static TransactionGroupTotals group(List<DayCurrencyTotal> rows, DateRange range, String defaultCurrency) {
        Map<LocalDate, DayAcc> days = new LinkedHashMap<>();
        for (DayCurrencyTotal row : rows) {
            DayAcc day = days.computeIfAbsent(row.date(), DayAcc::new);
            if (row.currency().equals(defaultCurrency)) {
                day.amount = day.amount.add(row.amount());
                day.count += row.count();
            } else {
                day.otherCount += row.count();
            }
        }

        Map<LocalDate, List<DayAcc>> weeks = new LinkedHashMap<>();
        days.values().stream()
                .sorted((a, b) -> b.date.compareTo(a.date))
                .forEach(day -> weeks.computeIfAbsent(weekStart(day.date), k -> new ArrayList<>()).add(day));

        List<TransactionGroupTotals.Week> result = new ArrayList<>();
        weeks.forEach((start, inWeek) -> {
            BigDecimal amount = BigDecimal.ZERO;
            long count = 0;
            long other = 0;
            List<TransactionGroupTotals.Day> dayList = new ArrayList<>();
            for (DayAcc day : inWeek) {
                amount = amount.add(day.amount);
                count += day.count;
                other += day.otherCount;
                dayList.add(new TransactionGroupTotals.Day(day.date, TransactionResponse.money(day.amount), day.count,
                        day.otherCount));
            }
            LocalDate end = start.plusDays(6);
            LocalDate clippedStart = range.from() != null && range.from().isAfter(start) ? range.from() : start;
            LocalDate clippedEnd = range.to() != null && range.to().isBefore(end) ? range.to() : end;
            result.add(new TransactionGroupTotals.Week(clippedStart, clippedEnd, TransactionResponse.money(amount),
                    count, other, dayList));
        });
        return new TransactionGroupTotals(defaultCurrency, result);
    }

    private static final class DayAcc {
        final LocalDate date;
        BigDecimal amount = BigDecimal.ZERO;
        long count;
        long otherCount;

        DayAcc(LocalDate date) {
            this.date = date;
        }
    }
}
