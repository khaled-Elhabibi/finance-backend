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
}
