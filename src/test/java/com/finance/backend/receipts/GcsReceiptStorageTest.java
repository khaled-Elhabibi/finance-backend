package com.finance.backend.receipts;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;

import com.google.cloud.storage.BlobId;
import com.google.cloud.storage.BlobInfo;
import com.google.cloud.storage.Storage;
import com.google.cloud.storage.StorageException;
import com.google.cloud.storage.contrib.nio.testing.LocalStorageHelper;

class GcsReceiptStorageTest {

    private static final String BUCKET = "receipts-test";

    @Test
    void storesObjectWithContentType() {
        Storage gcs = LocalStorageHelper.getOptions().getService();
        var storage = new GcsReceiptStorage(gcs, BUCKET);

        storage.store("receipts/2026/12/x.png", "image/png", new byte[] {7, 8});

        var blob = gcs.get(BlobId.of(BUCKET, "receipts/2026/12/x.png"));
        assertThat(blob).isNotNull();
        assertThat(blob.getContentType()).isEqualTo("image/png");
        assertThat(blob.getContent()).containsExactly(7, 8);
    }

    @Test
    void wrapsStorageErrors() {
        Storage gcs = mock(Storage.class);
        when(gcs.create(any(BlobInfo.class), any(byte[].class), any(Storage.BlobTargetOption[].class)))
                .thenThrow(new StorageException(403, "Forbidden"));
        var storage = new GcsReceiptStorage(gcs, BUCKET);

        assertThatThrownBy(() -> storage.store("k.jpg", "image/jpeg", new byte[] {1}))
                .isInstanceOf(ReceiptStorageException.class)
                .hasCauseInstanceOf(StorageException.class);
    }
}
