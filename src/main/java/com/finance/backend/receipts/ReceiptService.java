package com.finance.backend.receipts;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

@Service
public class ReceiptService {

    static final long MAX_SIZE = 10L * 1024 * 1024;

    /** Allowed content type → object key extension. */
    private static final Map<String, String> EXTENSIONS = Map.of(
            "image/jpeg", "jpg",
            "image/png", "png",
            "image/heic", "heic");

    /** Content types browsers send for the allowed formats, mapped to the canonical one. */
    private static final Map<String, String> ALIASES = Map.of(
            "image/jpg", "image/jpeg",
            "image/pjpeg", "image/jpeg",
            "image/heif", "image/heic");

    /** Used when the browser sends no useful type (common for HEIC outside Safari). */
    private static final Map<String, String> BY_FILE_EXTENSION = Map.of(
            "jpg", "image/jpeg",
            "jpeg", "image/jpeg",
            "png", "image/png",
            "heic", "image/heic",
            "heif", "image/heic");

    private static final Logger log = LoggerFactory.getLogger(ReceiptService.class);

    private final ReceiptStorage storage;
    private final ReceiptRepository repository;
    private final Clock clock;

    public ReceiptService(ReceiptStorage storage, ReceiptRepository repository, Clock clock) {
        this.storage = storage;
        this.repository = repository;
        this.clock = clock;
    }

    public ReceiptResponse upload(MultipartFile file) {
        if (file.isEmpty()) {
            throw new InvalidReceiptException("File is empty.");
        }
        String contentType = resolveContentType(file);
        if (contentType == null) {
            throw new InvalidReceiptException("Only JPG, PNG or HEIC images are allowed.");
        }
        if (file.getSize() > MAX_SIZE) {
            throw new InvalidReceiptException("File is larger than 10 MB.");
        }

        UUID id = UUID.randomUUID();
        Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
        var date = now.atZone(ZoneOffset.UTC);
        String key = String.format("receipts/%04d/%02d/%s.%s",
                date.getYear(), date.getMonthValue(), id, EXTENSIONS.get(contentType));

        storage.store(key, contentType, readBytes(file));
        Receipt receipt = new Receipt(id, key, file.getOriginalFilename(), contentType, file.getSize(), now);
        try {
            repository.insert(receipt);
        } catch (DataAccessException e) {
            removeOrphan(key);
            throw new ReceiptStorageException("Could not save the receipt.", e);
        }
        return new ReceiptResponse(id, receipt.fileName(), contentType, receipt.sizeBytes(), now);
    }

    /** The row could not be saved: take the image away again so it isn't left without one. */
    private void removeOrphan(String key) {
        try {
            storage.delete(key);
        } catch (RuntimeException e) {
            log.error("Could not delete {} after its row failed to save; it is now orphaned", key, e);
        }
    }

    private static String resolveContentType(MultipartFile file) {
        String type = file.getContentType() == null ? "" : file.getContentType().toLowerCase(Locale.ROOT).trim();
        type = ALIASES.getOrDefault(type, type);
        if (EXTENSIONS.containsKey(type)) {
            return type;
        }
        if (type.isEmpty() || type.equals("application/octet-stream")) {
            return BY_FILE_EXTENSION.get(extensionOf(file.getOriginalFilename()));
        }
        return null;
    }

    private static String extensionOf(String fileName) {
        if (fileName == null) {
            return "";
        }
        int dot = fileName.lastIndexOf('.');
        return dot < 0 ? "" : fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private static byte[] readBytes(MultipartFile file) {
        try {
            return file.getBytes();
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read the uploaded file", e);
        }
    }
}
