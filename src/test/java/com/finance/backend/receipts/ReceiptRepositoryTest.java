package com.finance.backend.receipts;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;

import com.finance.backend.TestcontainersConfiguration;

@SpringBootTest(properties = "app.storage.type=local")
@Import(TestcontainersConfiguration.class)
class ReceiptRepositoryTest {

    private static final Instant DAY = Instant.parse("2026-12-01T09:00:00Z");

    @Autowired
    ReceiptRepository repository;

    @Autowired
    JdbcClient jdbc;

    @BeforeEach
    void clean() {
        jdbc.sql("truncate receipts cascade").update();
    }

    @Test
    void migrationCreatesReceiptsTable() {
        assertThat(jdbc.sql("select count(*) from receipts").query(Long.class).single()).isZero();
    }

    @Test
    void insertAndFindById() {
        Instant at = Instant.parse("2026-12-09T14:32:10.123456789Z");
        Receipt r = new Receipt(UUID.randomUUID(), "receipts/2026/12/a.jpg", "IMG.JPG", "image/jpeg", 2_516_582, at);

        repository.insert(r);

        Receipt found = repository.findById(r.getId()).orElseThrow();
        assertThat(found).usingRecursiveComparison().ignoringFields("isNew").isEqualTo(new Receipt(r.getId(),
                r.getObjectKey(), r.getFileName(), r.getContentType(), r.getSizeBytes(), at.truncatedTo(ChronoUnit.MICROS)));
        assertThat(repository.findById(UUID.randomUUID())).isEmpty();
    }

    @Test
    void findPageNewestFirst() {
        Receipt oldest = insert(DAY);
        Receipt newest = insert(DAY.plus(2, ChronoUnit.DAYS));
        Receipt middle = insert(DAY.plus(1, ChronoUnit.DAYS));

        assertThat(ids(repository.findPage(ReceiptFilter.ALL, null, 10))).containsExactly(newest.getId(), middle.getId(), oldest.getId());
    }

    @Test
    void findPageAfterCursor() {
        List<Receipt> rows = new ArrayList<>();
        for (int i = 5; i >= 1; i--) {
            rows.add(insert(DAY.plus(i, ChronoUnit.HOURS)));
        }
        Receipt second = rows.get(1);

        List<Receipt> page = repository.findPage(ReceiptFilter.ALL, new ReceiptCursor(second.getUploadedAt(), second.getId()), 10);

        assertThat(ids(page)).containsExactly(rows.get(2).getId(), rows.get(3).getId(), rows.get(4).getId());
    }

    @Test
    void newerInsertDoesNotShiftNextPage() {
        List<Receipt> rows = new ArrayList<>();
        for (int i = 4; i >= 1; i--) {
            rows.add(insert(DAY.plus(i, ChronoUnit.HOURS)));
        }
        List<Receipt> first = repository.findPage(ReceiptFilter.ALL, null, 2);
        Receipt last = first.get(1);
        insert(DAY.plus(10, ChronoUnit.HOURS));

        List<Receipt> next = repository.findPage(ReceiptFilter.ALL, new ReceiptCursor(last.getUploadedAt(), last.getId()), 2);

        assertThat(ids(next)).containsExactly(rows.get(2).getId(), rows.get(3).getId());
    }

    @Test
    void sameUploadedAtSplitAcrossPages() {
        List<UUID> all = List.of(insert(DAY).getId(), insert(DAY).getId(), insert(DAY).getId());

        List<Receipt> first = repository.findPage(ReceiptFilter.ALL, null, 2);
        Receipt last = first.get(1);
        List<Receipt> second = repository.findPage(ReceiptFilter.ALL, new ReceiptCursor(last.getUploadedAt(), last.getId()), 2);

        List<UUID> seen = new ArrayList<>(ids(first));
        seen.addAll(ids(second));
        assertThat(seen).hasSize(3).containsExactlyInAnyOrderElementsOf(all);
    }

    @Test
    void duplicateObjectKeyFails() {
        repository.insert(new Receipt(UUID.randomUUID(), "receipts/2026/12/same.jpg", "a.jpg", "image/jpeg", 1, DAY));

        assertThatThrownBy(() -> repository.insert(
                new Receipt(UUID.randomUUID(), "receipts/2026/12/same.jpg", "b.jpg", "image/jpeg", 1, DAY)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }


    // ---- FIN-17

    @Test
    void newReceiptHasNoNameOrChanges() {
        Receipt r = insert(DAY);

        Receipt found = repository.findById(r.getId()).orElseThrow();
        assertThat(found.getName()).isNull();
        assertThat(found.getUpdatedAt()).isNull();
        assertThat(found.getImageReplacedAt()).isNull();
    }

    @Test
    void updateNameSetsNameAndUpdatedAt() {
        Receipt r = insert(DAY);
        Instant at = DAY.plus(1, ChronoUnit.HOURS);

        assertThat(repository.updateName(r.getId(), "Carrefour, weekly shop", at)).isEqualTo(1);

        Receipt found = repository.findById(r.getId()).orElseThrow();
        assertThat(found.getName()).isEqualTo("Carrefour, weekly shop");
        assertThat(found.getUpdatedAt()).isEqualTo(at);
        assertThat(found.getImageReplacedAt()).isNull();
        assertThat(found.getFileName()).isEqualTo(r.getFileName());
    }

    @Test
    void updateNameUnknownIdReturnsFalse() {
        assertThat(repository.updateName(UUID.randomUUID(), "x", DAY)).isZero();
    }

    @Test
    void nameLongerThan100IsRejectedByTheDatabase() {
        Receipt r = insert(DAY);

        assertThatThrownBy(() -> repository.updateName(r.getId(), "a".repeat(101), DAY))
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
    }

    @Test
    void replaceImageUpdatesFileFieldsAndKeepsNameAndUploadDate() {
        Receipt r = insert(DAY);
        repository.updateName(r.getId(), "Lunch", DAY);
        Instant at = DAY.plus(2, ChronoUnit.HOURS);

        assertThat(repository.replaceImage(r.getId(), "receipts/2026/12/new.png", "IMG_4822.png", "image/png", 3_100_000,
                at)).isEqualTo(1);

        Receipt found = repository.findById(r.getId()).orElseThrow();
        assertThat(found).usingRecursiveComparison().ignoringFields("isNew").isEqualTo(new Receipt(r.getId(),
                "receipts/2026/12/new.png", "IMG_4822.png", "image/png", 3_100_000, DAY, "Lunch", at, at));
    }

    @Test
    void replaceImageUnknownIdReturnsFalse() {
        assertThat(repository.replaceImage(UUID.randomUUID(), "k", "f.jpg", "image/jpeg", 1, DAY)).isZero();
    }

    @Test
    void deleteReturningKeyRemovesRow() {
        Receipt r = insert(DAY);

        assertThat(repository.deleteReturningKey(r.getId())).contains(r.getObjectKey());
        assertThat(repository.findById(r.getId())).isEmpty();
        assertThat(repository.deleteReturningKey(r.getId())).isEmpty();
    }

    // ---- FIN-26

    @Test
    void findPageFiltersByLinked() {
        Receipt oldest = insert(DAY);
        Receipt middle = insert(DAY.plus(1, ChronoUnit.DAYS));
        Receipt newest = insert(DAY.plus(2, ChronoUnit.DAYS));
        UUID transaction = link(middle);

        assertThat(ids(repository.findPage(ReceiptFilter.UNLINKED, null, 10)))
                .containsExactly(newest.getId(), oldest.getId());
        List<Receipt> linked = repository.findPage(ReceiptFilter.LINKED, null, 10);
        assertThat(ids(linked)).containsExactly(middle.getId());
        assertThat(linked.get(0).getTransaction().getId()).isEqualTo(transaction);
        assertThat(ids(repository.findPage(ReceiptFilter.ALL, null, 10)))
                .containsExactly(newest.getId(), middle.getId(), oldest.getId());
    }

    @Test
    void unlinkedPageAfterACursorWhoseReceiptGotLinked() {
        List<Receipt> rows = new ArrayList<>();
        for (int i = 4; i >= 1; i--) {
            rows.add(insert(DAY.plus(i, ChronoUnit.HOURS)));
        }
        List<Receipt> first = repository.findPage(ReceiptFilter.UNLINKED, null, 2);
        Receipt r3 = first.get(1);
        link(r3);

        List<Receipt> next = repository.findPage(ReceiptFilter.UNLINKED,
                new ReceiptCursor(r3.getUploadedAt(), r3.getId()), 10);

        assertThat(ids(next)).containsExactly(rows.get(2).getId(), rows.get(3).getId());
    }

    @Test
    void countByFilter() {
        insert(DAY);
        insert(DAY.plus(1, ChronoUnit.HOURS));
        link(insert(DAY.plus(2, ChronoUnit.HOURS)));

        assertThat(repository.count(ReceiptFilter.UNLINKED)).isEqualTo(2);
        assertThat(repository.count(ReceiptFilter.LINKED)).isEqualTo(1);
        assertThat(repository.count(ReceiptFilter.ALL)).isEqualTo(3);
    }

    private UUID link(Receipt receipt) {
        UUID id = UUID.randomUUID();
        UUID category = jdbc.sql("select id from categories where slug = 'food_drink'").query(UUID.class).single();
        jdbc.sql("insert into transactions (id, occurred_on, merchant, total_amount, currency, category_id,"
                + " receipt_id, created_at, updated_at) values (:id, current_date, 'x', 1, 'EGP', :cat,"
                + " :receipt, now(), now())").param("id", id).param("cat", category)
                .param("receipt", receipt.getId()).update();
        return id;
    }

    private Receipt insert(Instant at) {
        UUID id = UUID.randomUUID();
        Receipt r = new Receipt(id, "receipts/2026/12/" + id + ".jpg", id + ".jpg", "image/jpeg", 100, at);
        repository.insert(r);
        return r;
    }

    private static List<UUID> ids(List<Receipt> rows) {
        return rows.stream().map(Receipt::getId).toList();
    }
}
