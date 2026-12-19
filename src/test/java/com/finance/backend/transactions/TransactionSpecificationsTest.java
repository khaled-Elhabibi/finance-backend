package com.finance.backend.transactions;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

import com.finance.backend.TestcontainersConfiguration;
import com.finance.backend.categories.Category;
import com.finance.backend.categories.CategoryRepository;

/** FIN-27: the date filters, alone and combined, through {@code JpaSpecificationExecutor} on a real Postgres. */
@SpringBootTest(properties = "app.storage.type=local")
@Import(TestcontainersConfiguration.class)
class TransactionSpecificationsTest {

    private static final Instant AT = Instant.parse("2026-12-11T09:15:30Z");

    @Autowired
    TransactionRepository repository;

    @Autowired
    CategoryRepository categories;

    @Autowired
    JdbcClient jdbc;

    @BeforeEach
    void seed() {
        jdbc.sql("truncate transactions, receipts cascade").update();
        Category category = categories.findByArchivedAtIsNullOrderByPositionAscNameAsc().get(0);
        for (String date : List.of("2026-11-30", "2026-12-01", "2026-12-15", "2026-12-31")) {
            repository.saveAndFlush(new Transaction(UUID.randomUUID(), LocalDate.parse(date), null, "Shop",
                    BigDecimal.ONE, "EGP", category, null, null, "manual", AT, AT));
        }
    }

    private List<String> dates(DateRange range) {
        return repository.findAll(TransactionSpecifications.matching(new TransactionFilter(range, Set.of()))).stream()
                .map(t -> t.getOccurredOn().toString()).sorted().toList();
    }

    @Test
    void noDatesMatchEverything() {
        assertThat(dates(DateRange.ALL)).containsExactly("2026-11-30", "2026-12-01", "2026-12-15", "2026-12-31");
    }

    @Test
    void startDateAloneIsInclusive() {
        assertThat(dates(DateRange.parse("2026-12-01", null))).containsExactly("2026-12-01", "2026-12-15", "2026-12-31");
    }

    @Test
    void endDateAloneIsInclusive() {
        assertThat(dates(DateRange.parse(null, "2026-12-01"))).containsExactly("2026-11-30", "2026-12-01");
    }

    @Test
    void bothDatesAreInclusive() {
        assertThat(dates(DateRange.parse("2026-12-01", "2026-12-15"))).containsExactly("2026-12-01", "2026-12-15");
    }

    @Test
    void filtersCombineWithOtherSpecifications() {
        var spec = TransactionSpecifications.dateFrom(LocalDate.parse("2026-12-01"))
                .and(TransactionSpecifications.dateTo(null))
                .and(TransactionSpecifications.dateTo(LocalDate.parse("2026-12-01")));
        assertThat(repository.findAll(spec)).extracting(t -> t.getOccurredOn().toString()).containsExactly("2026-12-01");
    }
}
