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

        Receipt found = repository.findById(r.id()).orElseThrow();
        assertThat(found).isEqualTo(new Receipt(r.id(), r.objectKey(), r.fileName(), r.contentType(), r.sizeBytes(),
                at.truncatedTo(ChronoUnit.MICROS)));
        assertThat(repository.findById(UUID.randomUUID())).isEmpty();
    }

    @Test
    void findPageNewestFirst() {
        Receipt oldest = insert(DAY);
        Receipt newest = insert(DAY.plus(2, ChronoUnit.DAYS));
        Receipt middle = insert(DAY.plus(1, ChronoUnit.DAYS));

        assertThat(ids(repository.findPage(null, 10))).containsExactly(newest.id(), middle.id(), oldest.id());
    }

    @Test
    void findPageAfterCursor() {
        List<Receipt> rows = new ArrayList<>();
        for (int i = 5; i >= 1; i--) {
            rows.add(insert(DAY.plus(i, ChronoUnit.HOURS)));
        }
        Receipt second = rows.get(1);

        List<Receipt> page = repository.findPage(new ReceiptCursor(second.uploadedAt(), second.id()), 10);

        assertThat(ids(page)).containsExactly(rows.get(2).id(), rows.get(3).id(), rows.get(4).id());
    }

    @Test
    void newerInsertDoesNotShiftNextPage() {
        List<Receipt> rows = new ArrayList<>();
        for (int i = 4; i >= 1; i--) {
            rows.add(insert(DAY.plus(i, ChronoUnit.HOURS)));
        }
        List<Receipt> first = repository.findPage(null, 2);
        Receipt last = first.get(1);
        insert(DAY.plus(10, ChronoUnit.HOURS));

        List<Receipt> next = repository.findPage(new ReceiptCursor(last.uploadedAt(), last.id()), 2);

        assertThat(ids(next)).containsExactly(rows.get(2).id(), rows.get(3).id());
    }

    @Test
    void sameUploadedAtSplitAcrossPages() {
        List<UUID> all = List.of(insert(DAY).id(), insert(DAY).id(), insert(DAY).id());

        List<Receipt> first = repository.findPage(null, 2);
        Receipt last = first.get(1);
        List<Receipt> second = repository.findPage(new ReceiptCursor(last.uploadedAt(), last.id()), 2);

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

        Receipt found = repository.findById(r.id()).orElseThrow();
        assertThat(found.name()).isNull();
        assertThat(found.updatedAt()).isNull();
        assertThat(found.imageReplacedAt()).isNull();
    }

    @Test
    void updateNameSetsNameAndUpdatedAt() {
        Receipt r = insert(DAY);
        Instant at = DAY.plus(1, ChronoUnit.HOURS);

        assertThat(repository.updateName(r.id(), "Carrefour, weekly shop", at)).isTrue();

        Receipt found = repository.findById(r.id()).orElseThrow();
        assertThat(found.name()).isEqualTo("Carrefour, weekly shop");
        assertThat(found.updatedAt()).isEqualTo(at);
        assertThat(found.imageReplacedAt()).isNull();
        assertThat(found.fileName()).isEqualTo(r.fileName());
    }

    @Test
    void updateNameUnknownIdReturnsFalse() {
        assertThat(repository.updateName(UUID.randomUUID(), "x", DAY)).isFalse();
    }

    @Test
    void nameLongerThan100IsRejectedByTheDatabase() {
        Receipt r = insert(DAY);

        assertThatThrownBy(() -> repository.updateName(r.id(), "a".repeat(101), DAY))
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
    }

    @Test
    void replaceImageUpdatesFileFieldsAndKeepsNameAndUploadDate() {
        Receipt r = insert(DAY);
        repository.updateName(r.id(), "Lunch", DAY);
        Instant at = DAY.plus(2, ChronoUnit.HOURS);

        assertThat(repository.replaceImage(r.id(), "receipts/2026/12/new.png", "IMG_4822.png", "image/png", 3_100_000,
                at)).isTrue();

        Receipt found = repository.findById(r.id()).orElseThrow();
        assertThat(found).isEqualTo(new Receipt(r.id(), "receipts/2026/12/new.png", "IMG_4822.png", "image/png",
                3_100_000, DAY, "Lunch", at, at));
    }

    @Test
    void replaceImageUnknownIdReturnsFalse() {
        assertThat(repository.replaceImage(UUID.randomUUID(), "k", "f.jpg", "image/jpeg", 1, DAY)).isFalse();
    }

    @Test
    void deleteReturningKeyRemovesRow() {
        Receipt r = insert(DAY);

        assertThat(repository.deleteReturningKey(r.id())).contains(r.objectKey());
        assertThat(repository.findById(r.id())).isEmpty();
        assertThat(repository.deleteReturningKey(r.id())).isEmpty();
    }

    private Receipt insert(Instant at) {
        UUID id = UUID.randomUUID();
        Receipt r = new Receipt(id, "receipts/2026/12/" + id + ".jpg", id + ".jpg", "image/jpeg", 100, at);
        repository.insert(r);
        return r;
    }

    private static List<UUID> ids(List<Receipt> rows) {
        return rows.stream().map(Receipt::id).toList();
    }
}
