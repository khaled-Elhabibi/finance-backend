package com.finance.backend.transactions;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.finance.backend.transactions.TransactionQueries.DayCurrencyTotal;

class WeekGroupingTest {

    private static DayCurrencyTotal row(String date, String currency, long count, String amount) {
        return new DayCurrencyTotal(LocalDate.parse(date), currency, count, new BigDecimal(amount));
    }

    @Test
    void weekStartsOnSaturday() {
        // 2026-12-12 is a Saturday, 2026-12-18 the Friday after it.
        assertThat(WeekGrouping.weekStart(LocalDate.parse("2026-12-12"))).isEqualTo("2026-12-12");
        assertThat(WeekGrouping.weekStart(LocalDate.parse("2026-12-15"))).isEqualTo("2026-12-12");
        assertThat(WeekGrouping.weekStart(LocalDate.parse("2026-12-18"))).isEqualTo("2026-12-12");
        assertThat(WeekGrouping.weekStart(LocalDate.parse("2026-12-11"))).isEqualTo("2026-12-05");
    }

    @Test
    void fridayAndSaturdayFallInDifferentWeeks() {
        var totals = WeekGrouping.group(List.of(row("2026-12-12", "EGP", 1, "8.00"), row("2026-12-11", "EGP", 2, "3.50")),
                DateRange.ALL, "EGP");

        assertThat(totals.weeks()).hasSize(2);
        var thisWeek = totals.weeks().get(0);
        assertThat(thisWeek.start()).isEqualTo("2026-12-12");
        assertThat(thisWeek.end()).isEqualTo("2026-12-18");
        assertThat(thisWeek.amount()).isEqualTo("8.00");
        var lastWeek = totals.weeks().get(1);
        assertThat(lastWeek.start()).isEqualTo("2026-12-05");
        assertThat(lastWeek.end()).isEqualTo("2026-12-11");
        assertThat(lastWeek.amount()).isEqualTo("3.50");
        assertThat(lastWeek.count()).isEqualTo(2);
    }

    @Test
    void weekIsTheSumOfItsDaysNewestFirst() {
        var totals = WeekGrouping.group(List.of(row("2026-12-15", "EGP", 4, "1239.00"),
                row("2026-12-14", "EGP", 2, "420.00"), row("2026-12-12", "EGP", 6, "8686.00")), DateRange.ALL, "EGP");

        var week = totals.weeks().get(0);
        assertThat(week.amount()).isEqualTo("10345.00");
        assertThat(week.count()).isEqualTo(12);
        assertThat(week.days()).extracting(TransactionGroupTotals.Day::date)
                .containsExactly(LocalDate.parse("2026-12-15"), LocalDate.parse("2026-12-14"),
                        LocalDate.parse("2026-12-12"));
        assertThat(week.days().get(0).amount()).isEqualTo("1239.00");
    }

    @Test
    void otherCurrenciesAreCountedNotAdded() {
        var totals = WeekGrouping.group(List.of(row("2026-12-14", "EGP", 1, "10.00"), row("2026-12-14", "USD", 2, "30.00"),
                row("2026-12-13", "USD", 1, "5.00")), DateRange.ALL, "EGP");

        var week = totals.weeks().get(0);
        assertThat(week.amount()).isEqualTo("10.00");
        assertThat(week.count()).isEqualTo(1);
        assertThat(week.otherCount()).isEqualTo(3);
        var onlyUsd = week.days().get(1);
        assertThat(onlyUsd.amount()).isEqualTo("0.00");
        assertThat(onlyUsd.count()).isZero();
        assertThat(onlyUsd.otherCount()).isEqualTo(1);
    }

    @Test
    void weekIsClippedToTheRange() {
        var range = new DateRange(LocalDate.parse("2026-12-14"), LocalDate.parse("2026-12-15"));
        var totals = WeekGrouping.group(List.of(row("2026-12-15", "EGP", 1, "1.00")), range, "EGP");

        assertThat(totals.weeks().get(0).start()).isEqualTo("2026-12-14");
        assertThat(totals.weeks().get(0).end()).isEqualTo("2026-12-15");
    }

    @Test
    void noRowsNoWeeks() {
        var totals = WeekGrouping.group(List.of(), DateRange.ALL, "EGP");
        assertThat(totals.currency()).isEqualTo("EGP");
        assertThat(totals.weeks()).isEmpty();
    }
}
