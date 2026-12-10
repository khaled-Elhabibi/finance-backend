package com.finance.backend.receipts;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LocalReceiptStorageTest {

    @TempDir
    Path dir;

    @Test
    void storesBytesUnderKeyCreatingFolders() throws Exception {
        var storage = new LocalReceiptStorage(dir);

        storage.store("receipts/2026/12/x.jpg", "image/jpeg", new byte[] {1, 2, 3});

        assertThat(Files.readAllBytes(dir.resolve("receipts/2026/12/x.jpg"))).containsExactly(1, 2, 3);
    }

    @Test
    void rejectsKeysThatEscapeTheFolder() {
        var storage = new LocalReceiptStorage(dir);

        org.assertj.core.api.Assertions.assertThatThrownBy(
                () -> storage.store("../outside.jpg", "image/jpeg", new byte[] {1}))
                .isInstanceOf(ReceiptStorageException.class);
    }

    @Test
    void readReturnsStoredBytes() {
        var storage = new LocalReceiptStorage(dir);
        storage.store("receipts/2026/12/x.jpg", "image/jpeg", new byte[] {4, 5});

        assertThat(storage.read("receipts/2026/12/x.jpg")).hasValueSatisfying(b -> assertThat(b).containsExactly(4, 5));
    }

    @Test
    void readMissingIsEmpty() {
        assertThat(new LocalReceiptStorage(dir).read("receipts/2026/12/none.jpg")).isEmpty();
    }

    @Test
    void deleteRemovesFile() {
        var storage = new LocalReceiptStorage(dir);
        storage.store("receipts/2026/12/x.jpg", "image/jpeg", new byte[] {1});

        storage.delete("receipts/2026/12/x.jpg");

        assertThat(Files.exists(dir.resolve("receipts/2026/12/x.jpg"))).isFalse();
    }

    @Test
    void deleteMissingIsNoOp() {
        new LocalReceiptStorage(dir).delete("receipts/2026/12/none.jpg");
    }

    @Test
    void readRejectsKeyOutsideRoot() {
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> new LocalReceiptStorage(dir).read("../outside.jpg"))
                .isInstanceOf(ReceiptStorageException.class);
    }
}
