package com.finance.backend.receipts;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Optional;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.mock.web.MockMultipartFile;

class ReceiptServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-09T10:15:30Z");
    private static final int MAX = 10 * 1024 * 1024;

    private final RecordingStorage storage = new RecordingStorage();
    private final ReceiptRepository repository = mock(ReceiptRepository.class);
    private final ReceiptService service = new ReceiptService(storage, repository, Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void rejectsEmptyFile() {
        var file = new MockMultipartFile("file", "r.jpg", "image/jpeg", new byte[0]);

        assertThatThrownBy(() -> service.upload(file))
                .isInstanceOf(InvalidReceiptException.class)
                .hasMessage("File is empty.");
        assertThat(storage.objects).isEmpty();
    }

    @Test
    void rejectsNonImage() {
        var file = new MockMultipartFile("file", "notes.txt", "text/plain", new byte[] {1});

        assertThatThrownBy(() -> service.upload(file))
                .isInstanceOf(InvalidReceiptException.class)
                .hasMessage("Only JPG, PNG or HEIC images are allowed.");
    }

    @Test
    void rejectsPdfEvenWithImageExtensionMissing() {
        var file = new MockMultipartFile("file", "receipt.pdf", "application/pdf", new byte[] {1});

        assertThatThrownBy(() -> service.upload(file))
                .hasMessage("Only JPG, PNG or HEIC images are allowed.");
    }

    @Test
    void rejectsOver10Mb() {
        var file = new MockMultipartFile("file", "big.png", "image/png", new byte[MAX + 1]);

        assertThatThrownBy(() -> service.upload(file))
                .isInstanceOf(InvalidReceiptException.class)
                .hasMessage("File is larger than 10 MB.");
    }

    @Test
    void acceptsExactly10Mb() {
        var file = new MockMultipartFile("file", "big.png", "image/png", new byte[MAX]);

        assertThat(service.upload(file).size()).isEqualTo(MAX);
    }

    @Test
    void acceptsHeicWithOctetStreamType() {
        var file = new MockMultipartFile("file", "receipt.HEIC", "application/octet-stream", new byte[] {1, 2});

        var response = service.upload(file);

        assertThat(response.contentType()).isEqualTo("image/heic");
        assertThat(storage.objects).containsOnlyKeys("receipts/2026/12/" + response.id() + ".heic");
    }

    @Test
    void acceptsHeicWithEmptyType() {
        var file = new MockMultipartFile("file", "receipt.heic", "", new byte[] {1});

        assertThat(service.upload(file).contentType()).isEqualTo("image/heic");
    }

    @Test
    void keyUsesYearMonthUuidAndLowercaseExtFromContentType() {
        var file = new MockMultipartFile("file", "IMG.JPG", "image/jpeg", new byte[] {9});

        var response = service.upload(file);

        assertThat(storage.objects).containsOnlyKeys("receipts/2026/12/" + response.id() + ".jpg");
    }

    @Test
    void fileWithoutExtensionUsesContentType() {
        var file = new MockMultipartFile("file", "photo", "image/png", new byte[] {9});

        var response = service.upload(file);

        assertThat(storage.objects).containsOnlyKeys("receipts/2026/12/" + response.id() + ".png");
    }

    @Test
    void storesBytesAndReturnsMetadata() {
        byte[] data = {1, 2, 3};
        var file = new MockMultipartFile("file", "receipt_0912.jpg", "image/jpeg", data);

        var response = service.upload(file);

        assertThat(response.id()).isNotNull();
        assertThat(response.fileName()).isEqualTo("receipt_0912.jpg");
        assertThat(response.contentType()).isEqualTo("image/jpeg");
        assertThat(response.size()).isEqualTo(3);
        assertThat(response.uploadedAt()).isEqualTo(NOW);
        var stored = storage.objects.get("receipts/2026/12/" + response.id() + ".jpg");
        assertThat(stored.data()).containsExactly(data);
        assertThat(stored.contentType()).isEqualTo("image/jpeg");
    }

    @Test
    void uploadInsertsRowWithSameIdAndKey() {
        var file = new MockMultipartFile("file", "IMG.JPG", "image/jpeg", new byte[] {1, 2});

        var response = service.upload(file);

        var row = ArgumentCaptor.forClass(Receipt.class);
        verify(repository).insert(row.capture());
        assertThat(row.getValue()).isEqualTo(new Receipt(response.id(), "receipts/2026/12/" + response.id() + ".jpg",
                "IMG.JPG", "image/jpeg", 2, NOW));
    }

    @Test
    void insertFailureDeletesImageAndThrows() {
        doThrow(new DataAccessResourceFailureException("db down")).when(repository).insert(any());
        var file = new MockMultipartFile("file", "IMG.JPG", "image/jpeg", new byte[] {1});

        assertThatThrownBy(() -> service.upload(file))
                .isInstanceOf(ReceiptStorageException.class)
                .hasMessage("Could not save the receipt.");
        assertThat(storage.objects).isEmpty();
        assertThat(storage.deleted).hasSize(1);
    }

    @Test
    void insertFailureAndDeleteFailureStillThrowsStorageException() {
        doThrow(new DataAccessResourceFailureException("db down")).when(repository).insert(any());
        storage.failDeletes = true;
        var file = new MockMultipartFile("file", "IMG.JPG", "image/jpeg", new byte[] {1});

        assertThatThrownBy(() -> service.upload(file))
                .isInstanceOf(ReceiptStorageException.class)
                .hasMessage("Could not save the receipt.");
    }

    @Test
    void storeFailureDoesNotInsert() {
        storage.failStores = true;
        var file = new MockMultipartFile("file", "IMG.JPG", "image/jpeg", new byte[] {1});

        assertThatThrownBy(() -> service.upload(file)).isInstanceOf(ReceiptStorageException.class);
        verify(repository, never()).insert(any());
    }

    @Test
    void uploadedAtMatchesWhatTheDatabaseStores() {
        var clock = Clock.fixed(Instant.parse("2026-12-09T10:15:30.123456789Z"), ZoneOffset.UTC);
        var nanoService = new ReceiptService(storage, repository, clock);

        var response = nanoService.upload(new MockMultipartFile("file", "a.jpg", "image/jpeg", new byte[] {1}));

        assertThat(response.uploadedAt()).isEqualTo(Instant.parse("2026-12-09T10:15:30.123456Z"));
    }

    record Stored(String contentType, byte[] data) {}

    static class RecordingStorage implements ReceiptStorage {
        final Map<String, Stored> objects = new HashMap<>();
        final List<String> deleted = new ArrayList<>();
        boolean failStores;
        boolean failDeletes;

        @Override
        public void store(String key, String contentType, byte[] data) {
            if (failStores) {
                throw new ReceiptStorageException("store failed", null);
            }
            objects.put(key, new Stored(contentType, data));
        }

        @Override
        public Optional<byte[]> read(String key) {
            return Optional.ofNullable(objects.get(key)).map(Stored::data);
        }

        @Override
        public void delete(String key) {
            if (failDeletes) {
                throw new ReceiptStorageException("delete failed", null);
            }
            deleted.add(key);
            objects.remove(key);
        }
    }
}
