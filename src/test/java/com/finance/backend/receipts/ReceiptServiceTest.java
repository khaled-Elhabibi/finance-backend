package com.finance.backend.receipts;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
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
        assertThat(row.getValue()).usingRecursiveComparison().isEqualTo(new Receipt(response.id(),
                "receipts/2026/12/" + response.id() + ".jpg", "IMG.JPG", "image/jpeg", 2, NOW));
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

    @Test
    void listAsksForPageSizePlusOne() {
        service.list(20, null, ReceiptFilter.ALL);

        verify(repository).findPage(ReceiptFilter.ALL, null, 21);
    }

    @Test
    void listReturnsTokenWhenMoreRows() {
        List<Receipt> rows = rows(21);
        when(repository.findPage(ReceiptFilter.ALL, null, 21)).thenReturn(rows);

        ReceiptPage page = service.list(20, null, ReceiptFilter.ALL);

        assertThat(page.items()).hasSize(20);
        assertThat(page.items().get(19).id()).isEqualTo(rows.get(19).getId());
        assertThat(ReceiptCursor.decode(page.nextPageToken()))
                .isEqualTo(new ReceiptCursor(rows.get(19).getUploadedAt(), rows.get(19).getId()));
    }

    @Test
    void listOmitsTokenOnLastPage() {
        when(repository.findPage(ReceiptFilter.ALL, null, 21)).thenReturn(rows(5));

        ReceiptPage page = service.list(20, null, ReceiptFilter.ALL);

        assertThat(page.items()).hasSize(5);
        assertThat(page.nextPageToken()).isNull();
    }

    @Test
    void listMapsRowsToResponses() {
        Receipt r = rows(1).get(0);
        when(repository.findPage(ReceiptFilter.ALL, null, 21)).thenReturn(List.of(r));

        assertThat(service.list(20, null, ReceiptFilter.ALL).items()).containsExactly(
                new ReceiptResponse(r.getId(), r.getFileName(), r.getContentType(), r.getSizeBytes(), r.getUploadedAt()));
    }

    @Test
    void pageSizeIsCappedAt100() {
        service.list(500, null, ReceiptFilter.ALL);

        verify(repository).findPage(ReceiptFilter.ALL, null, 101);
    }

    @Test
    void rejectsPageSizeBelowOne() {
        assertThatThrownBy(() -> service.list(0, null, ReceiptFilter.ALL))
                .isInstanceOf(InvalidReceiptException.class)
                .hasMessage("Page size must be at least 1.");
    }

    @Test
    void listPassesDecodedCursor() {
        var cursor = new ReceiptCursor(NOW, UUID.randomUUID());

        service.list(20, cursor.encode(), ReceiptFilter.ALL);

        verify(repository).findPage(ReceiptFilter.ALL, cursor, 21);
    }

    @Test
    void listWrapsDataAccessErrors() {
        when(repository.findPage(ReceiptFilter.ALL, null, 21)).thenThrow(new DataAccessResourceFailureException("db down"));

        assertThatThrownBy(() -> service.list(20, null, ReceiptFilter.ALL))
                .isInstanceOf(ReceiptStorageException.class)
                .extracting(e -> ((ReceiptStorageException) e).userMessage())
                .isEqualTo("Could not load receipts.");
    }

    @Test
    void imageReadsByObjectKey() {
        Receipt r = new Receipt(UUID.randomUUID(), "receipts/2026/12/x.png", "x.png", "image/png", 2, NOW);
        when(repository.findById(r.getId())).thenReturn(Optional.of(r));
        storage.store("receipts/2026/12/x.png", "image/png", new byte[] {5, 6});

        ReceiptImage image = service.image(r.getId());

        assertThat(image.contentType()).isEqualTo("image/png");
        assertThat(image.data()).containsExactly(5, 6);
    }

    @Test
    void imageUnknownIdThrowsNotFound() {
        assertThatThrownBy(() -> service.image(UUID.randomUUID())).isInstanceOf(ReceiptNotFoundException.class);
    }

    @Test
    void imageMissingObjectThrowsNotFound() {
        Receipt r = new Receipt(UUID.randomUUID(), "receipts/2026/12/gone.png", "x.png", "image/png", 2, NOW);
        when(repository.findById(r.getId())).thenReturn(Optional.of(r));

        assertThatThrownBy(() -> service.image(r.getId())).isInstanceOf(ReceiptNotFoundException.class);
    }

    @Test
    void imageWrapsDataAccessErrors() {
        when(repository.findById(any())).thenThrow(new DataAccessResourceFailureException("db down"));

        assertThatThrownBy(() -> service.image(UUID.randomUUID()))
                .isInstanceOf(ReceiptStorageException.class)
                .extracting(e -> ((ReceiptStorageException) e).userMessage())
                .isEqualTo("Could not load receipts.");
    }


    // ---- FIN-17: get, rename, replace photo, delete

    private Receipt saved(String name) {
        UUID id = UUID.randomUUID();
        return new Receipt(id, "receipts/2026/12/" + id + ".jpg", "receipt_0912.jpg", "image/jpeg", 3, NOW, name,
                null, null);
    }

    @Test
    void getReturnsReceiptWithNameFallingBackToFileName() {
        Receipt r = saved(null);
        when(repository.findById(r.getId())).thenReturn(Optional.of(r));

        ReceiptResponse response = service.get(r.getId());

        assertThat(response.name()).isEqualTo("receipt_0912.jpg");
        assertThat(response.fileName()).isEqualTo("receipt_0912.jpg");
        assertThat(response.updatedAt()).isNull();
    }

    @Test
    void getReturnsSavedName() {
        Receipt r = saved("Carrefour, weekly shop");
        when(repository.findById(r.getId())).thenReturn(Optional.of(r));

        assertThat(service.get(r.getId()).name()).isEqualTo("Carrefour, weekly shop");
    }

    @Test
    void getUnknownThrowsNotFound() {
        assertThatThrownBy(() -> service.get(UUID.randomUUID())).isInstanceOf(ReceiptNotFoundException.class);
    }

    @Test
    void getWrapsDataAccessErrors() {
        when(repository.findById(any())).thenThrow(new DataAccessResourceFailureException("db down"));

        assertThatThrownBy(() -> service.get(UUID.randomUUID()))
                .isInstanceOf(ReceiptStorageException.class)
                .extracting(e -> ((ReceiptStorageException) e).userMessage())
                .isEqualTo("Could not load receipts.");
    }

    @Test
    void renameTrimsSavesAndReturnsReceipt() {
        Receipt r = saved(null);
        when(repository.updateName(r.getId(), "Carrefour, weekly shop", NOW)).thenReturn(1);
        when(repository.findById(r.getId())).thenReturn(Optional.of(saved("Carrefour, weekly shop")));

        ReceiptResponse response = service.rename(r.getId(), "  Carrefour, weekly shop  ");

        verify(repository).updateName(r.getId(), "Carrefour, weekly shop", NOW);
        assertThat(response.name()).isEqualTo("Carrefour, weekly shop");
    }

    @Test
    void renameRejectsBlankName() {
        assertThatThrownBy(() -> service.rename(UUID.randomUUID(), "   "))
                .isInstanceOf(InvalidReceiptException.class)
                .hasMessage("Enter a name for this receipt.");
        verify(repository, never()).updateName(any(), any(), any());
    }

    @Test
    void renameRejectsMissingName() {
        assertThatThrownBy(() -> service.rename(UUID.randomUUID(), null))
                .isInstanceOf(InvalidReceiptException.class)
                .hasMessage("Enter a name for this receipt.");
    }

    @Test
    void renameRejectsMoreThan100Characters() {
        assertThatThrownBy(() -> service.rename(UUID.randomUUID(), "a".repeat(101)))
                .isInstanceOf(InvalidReceiptException.class)
                .hasMessage("Use 100 characters or fewer.");
    }

    @Test
    void renameCountsCharactersNotUtf16Units() {
        String name = "🧾".repeat(100);
        UUID id = UUID.randomUUID();
        when(repository.updateName(id, name, NOW)).thenReturn(1);
        when(repository.findById(id)).thenReturn(Optional.of(saved(name)));

        assertThat(service.rename(id, name).name()).isEqualTo(name);
    }

    @Test
    void renameUnknownThrowsNotFound() {
        assertThatThrownBy(() -> service.rename(UUID.randomUUID(), "Lunch"))
                .isInstanceOf(ReceiptNotFoundException.class);
    }

    @Test
    void renameWrapsDataAccessErrors() {
        when(repository.updateName(any(), any(), any())).thenThrow(new DataAccessResourceFailureException("db down"));

        assertThatThrownBy(() -> service.rename(UUID.randomUUID(), "Lunch"))
                .isInstanceOf(ReceiptStorageException.class)
                .extracting(e -> ((ReceiptStorageException) e).userMessage())
                .isEqualTo("Could not save the receipt.");
    }

    @Test
    void replaceStoresNewImageUpdatesRowThenDeletesOld() {
        Receipt r = saved("Lunch");
        storage.store(r.getObjectKey(), "image/jpeg", new byte[] {1});
        when(repository.findById(r.getId())).thenReturn(Optional.of(r));
        when(repository.replaceImage(any(), any(), any(), any(), any(Long.class), any())).thenReturn(1);
        var file = new MockMultipartFile("file", "IMG_4822.PNG", "image/png", new byte[] {4, 5});

        service.replaceImage(r.getId(), file);

        var key = ArgumentCaptor.forClass(String.class);
        verify(repository).replaceImage(org.mockito.ArgumentMatchers.eq(r.getId()), key.capture(),
                org.mockito.ArgumentMatchers.eq("IMG_4822.PNG"), org.mockito.ArgumentMatchers.eq("image/png"),
                org.mockito.ArgumentMatchers.eq(2L), org.mockito.ArgumentMatchers.eq(NOW));
        assertThat(key.getValue()).startsWith("receipts/2026/12/").endsWith(".png").isNotEqualTo(r.getObjectKey());
        assertThat(storage.objects).containsOnlyKeys(key.getValue());
        assertThat(storage.objects.get(key.getValue()).data()).containsExactly(4, 5);
        assertThat(storage.deleted).containsExactly(r.getObjectKey());
    }

    @Test
    void replaceValidatesFileLikeUpload() {
        Receipt r = saved(null);
        when(repository.findById(r.getId())).thenReturn(Optional.of(r));
        var file = new MockMultipartFile("file", "notes.txt", "text/plain", new byte[] {1});

        assertThatThrownBy(() -> service.replaceImage(r.getId(), file))
                .isInstanceOf(InvalidReceiptException.class)
                .hasMessage("Only JPG, PNG or HEIC images are allowed.");
        assertThat(storage.objects).isEmpty();
        verify(repository, never()).replaceImage(any(), any(), any(), any(), any(Long.class), any());
    }

    @Test
    void replaceUnknownIdThrowsNotFoundWithoutStoring() {
        var file = new MockMultipartFile("file", "a.jpg", "image/jpeg", new byte[] {1});

        assertThatThrownBy(() -> service.replaceImage(UUID.randomUUID(), file))
                .isInstanceOf(ReceiptNotFoundException.class);
        assertThat(storage.objects).isEmpty();
    }

    @Test
    void replaceRowUpdateFailureDeletesNewImageAndKeepsOld() {
        Receipt r = saved(null);
        storage.store(r.getObjectKey(), "image/jpeg", new byte[] {1});
        when(repository.findById(r.getId())).thenReturn(Optional.of(r));
        when(repository.replaceImage(any(), any(), any(), any(), any(Long.class), any()))
                .thenThrow(new DataAccessResourceFailureException("db down"));
        var file = new MockMultipartFile("file", "b.jpg", "image/jpeg", new byte[] {2});

        assertThatThrownBy(() -> service.replaceImage(r.getId(), file))
                .isInstanceOf(ReceiptStorageException.class)
                .extracting(e -> ((ReceiptStorageException) e).userMessage())
                .isEqualTo("Could not replace the photo.");
        assertThat(storage.objects).containsOnlyKeys(r.getObjectKey());
    }

    @Test
    void replaceRowGoneAfterStoreRemovesNewImageAndThrowsNotFound() {
        Receipt r = saved(null);
        when(repository.findById(r.getId())).thenReturn(Optional.of(r));
        var file = new MockMultipartFile("file", "b.jpg", "image/jpeg", new byte[] {2});

        assertThatThrownBy(() -> service.replaceImage(r.getId(), file)).isInstanceOf(ReceiptNotFoundException.class);
        assertThat(storage.objects).isEmpty();
    }

    @Test
    void replaceStillSucceedsWhenOldImageCannotBeDeleted() {
        Receipt r = saved(null);
        when(repository.findById(r.getId())).thenReturn(Optional.of(r));
        when(repository.replaceImage(any(), any(), any(), any(), any(Long.class), any())).thenReturn(1);
        storage.failDeletes = true;
        var file = new MockMultipartFile("file", "b.jpg", "image/jpeg", new byte[] {2});

        assertThat(service.replaceImage(r.getId(), file)).isNotNull();
    }

    @Test
    void deleteRemovesRowThenImage() {
        UUID id = UUID.randomUUID();
        storage.store("receipts/2026/12/x.jpg", "image/jpeg", new byte[] {1});
        when(repository.deleteReturningKey(id)).thenReturn(Optional.of("receipts/2026/12/x.jpg"));

        service.delete(id);

        assertThat(storage.objects).isEmpty();
        assertThat(storage.deleted).containsExactly("receipts/2026/12/x.jpg");
    }

    @Test
    void deleteUnknownThrowsNotFound() {
        assertThatThrownBy(() -> service.delete(UUID.randomUUID())).isInstanceOf(ReceiptNotFoundException.class);
        assertThat(storage.deleted).isEmpty();
    }

    @Test
    void deleteDatabaseFailureKeepsImage() {
        storage.store("receipts/2026/12/x.jpg", "image/jpeg", new byte[] {1});
        when(repository.deleteReturningKey(any())).thenThrow(new DataAccessResourceFailureException("db down"));

        assertThatThrownBy(() -> service.delete(UUID.randomUUID()))
                .isInstanceOf(ReceiptStorageException.class)
                .extracting(e -> ((ReceiptStorageException) e).userMessage())
                .isEqualTo("Could not delete the receipt.");
        assertThat(storage.objects).containsOnlyKeys("receipts/2026/12/x.jpg");
    }

    @Test
    void deleteStillSucceedsWhenImageCannotBeDeleted() {
        UUID id = UUID.randomUUID();
        when(repository.deleteReturningKey(id)).thenReturn(Optional.of("receipts/2026/12/x.jpg"));
        storage.failDeletes = true;

        service.delete(id);

        verify(repository).deleteReturningKey(id);
    }

    private static List<Receipt> rows(int n) {
        List<Receipt> rows = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            UUID id = UUID.randomUUID();
            rows.add(new Receipt(id, "receipts/2026/12/" + id + ".jpg", "r" + i + ".jpg", "image/jpeg", 10 + i,
                    NOW.minusSeconds(i)));
        }
        return rows;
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
