package com.finance.backend.transactions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;

import com.finance.backend.TestcontainersConfiguration;
import com.finance.backend.categories.Category;
import com.finance.backend.categories.CategoryRepository;
import com.finance.backend.receipts.Receipt;
import com.finance.backend.receipts.ReceiptRepository;

/** The JPA mapping of transactions against the Flyway schema in a real Postgres. */
@SpringBootTest(properties = "app.storage.type=local")
@Import(TestcontainersConfiguration.class)
class TransactionRepositoryTest {

    private static final Instant AT = Instant.parse("2026-12-11T09:15:30.123456789Z");

    @Autowired
    TransactionRepository repository;

    @Autowired
    CategoryRepository categories;

    @Autowired
    ReceiptRepository receipts;

    @Autowired
    TransactionTemplate tx;

    @Autowired
    JdbcClient jdbc;

    Category category;

    @BeforeEach
    void clean() {
        jdbc.sql("truncate transactions, receipts cascade").update();
        category = categories.findByArchivedAtIsNullOrderByPositionAscNameAsc().get(0);
    }

    @Test
    void savesMoneyExactlyAndTimesInUtcMicros() {
        Transaction t = transaction(null);
        t.addItem(UUID.randomUUID(), "Rice", new BigDecimal("0.125"), new BigDecimal("80.10"));
        t.addItem(UUID.randomUUID(), "Oil", new BigDecimal("2"), new BigDecimal("99999.99"));
        repository.saveAndFlush(t);

        var row = jdbc.sql("select total_amount::text, created_at = '2026-12-11 09:15:30.123456+00' as micros"
                + " from transactions").query((rs, n) -> rs.getString(1) + "|" + rs.getBoolean(2)).single();
        assertThat(row).isEqualTo("12345678.91|true");
        assertThat(jdbc.sql("select name || ':' || quantity || ':' || unit_price from transaction_items order by position")
                .query(String.class).list()).containsExactly("Rice:0.125:80.10", "Oil:2.000:99999.99");
    }

    @Test
    void readsItemsBackInEntryOrder() {
        Transaction t = transaction(null);
        t.addItem(UUID.randomUUID(), "First", BigDecimal.ONE, BigDecimal.TEN);
        t.addItem(UUID.randomUUID(), "Second", BigDecimal.ONE, BigDecimal.TEN);
        t.addItem(UUID.randomUUID(), "Third", BigDecimal.ONE, BigDecimal.TEN);
        repository.saveAndFlush(t);

        var names = tx.execute(status -> repository.findById(t.getId()).orElseThrow().getItems().stream()
                .map(TransactionItem::getName).toList());
        assertThat(names).containsExactly("First", "Second", "Third");
    }

    /** What TransactionService relies on to turn a lost race into a 409. */
    @Test
    void secondTransactionForAReceiptIsADataIntegrityViolation() {
        Receipt receipt = new Receipt(UUID.randomUUID(), "receipts/2026/12/x.jpg", "x.jpg", "image/jpeg", 1, AT);
        receipts.insert(receipt);
        repository.saveAndFlush(transaction(receipt));

        assertThatThrownBy(() -> repository.saveAndFlush(transaction(receipt)))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(repository.findIdByReceiptId(receipt.getId())).isPresent();
    }

    private Transaction transaction(Receipt receipt) {
        return new Transaction(UUID.randomUUID(), LocalDate.of(2026, 12, 11), null, "Shop", new BigDecimal("12345678.91"),
                "EGP", category, null, receipt, "manual", AT, AT);
    }
}
