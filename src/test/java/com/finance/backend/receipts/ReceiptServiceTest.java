package com.finance.backend.receipts;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

class ReceiptServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-09T10:15:30Z");
    private static final int MAX = 10 * 1024 * 1024;

    private final RecordingStorage storage = new RecordingStorage();
    private final ReceiptService service = new ReceiptService(storage, Clock.fixed(NOW, ZoneOffset.UTC));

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

    record Stored(String contentType, byte[] data) {}

    static class RecordingStorage implements ReceiptStorage {
        final Map<String, Stored> objects = new HashMap<>();

        @Override
        public void store(String key, String contentType, byte[] data) {
            objects.put(key, new Stored(contentType, data));
        }
    }
}
