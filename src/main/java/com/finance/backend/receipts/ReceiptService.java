package com.finance.backend.receipts;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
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
    static final int MAX_PAGE_SIZE = 100;
    static final int MAX_NAME_LENGTH = 100;
    private static final String LOAD_FAILED = "Could not load receipts.";
    private static final String REPLACE_FAILED = "Could not replace the photo.";
    private static final String DELETE_FAILED = "Could not delete the receipt.";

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
        String contentType = validate(file);
        UUID id = UUID.randomUUID();
        Instant now = now();
        String key = objectKey(now, id, contentType);

        storage.store(key, contentType, readBytes(file));
        Receipt receipt = new Receipt(id, key, file.getOriginalFilename(), contentType, file.getSize(), now);
        try {
            repository.insert(receipt);
        } catch (DataAccessException e) {
            removeOrphan(key);
            throw new ReceiptStorageException("Could not save the receipt.", e);
        }
        return ReceiptResponse.of(receipt);
    }

    public ReceiptResponse get(UUID id) {
        return ReceiptResponse.of(find(id));
    }

    public ReceiptResponse rename(UUID id, String name) {
        String trimmed = name == null ? "" : name.strip();
        if (trimmed.isEmpty()) {
            throw new InvalidReceiptException("Enter a name for this receipt.");
        }
        if (trimmed.codePointCount(0, trimmed.length()) > MAX_NAME_LENGTH) {
            throw new InvalidReceiptException("Use " + MAX_NAME_LENGTH + " characters or fewer.");
        }
        boolean updated;
        try {
            updated = repository.updateName(id, trimmed, now()) == 1;
        } catch (DataAccessException e) {
            throw new ReceiptStorageException("Renaming receipt " + id + " failed", e);
        }
        if (!updated) {
            throw new ReceiptNotFoundException();
        }
        return get(id);
    }

    /**
     * Stores the new image under a new key, points the row at it, then deletes the old image. A failure before the
     * row is updated leaves the receipt exactly as it was; a leftover old image is only logged.
     */
    public ReceiptResponse replaceImage(UUID id, MultipartFile file) {
        String contentType = validate(file);
        Receipt current = find(id);
        Instant now = now();
        String key = objectKey(now, UUID.randomUUID(), contentType);

        storage.store(key, contentType, readBytes(file));
        boolean updated;
        try {
            updated = repository.replaceImage(id, key, file.getOriginalFilename(), contentType, file.getSize(), now) == 1;
        } catch (DataAccessException e) {
            removeOrphan(key);
            throw new ReceiptStorageException("Replacing the photo of " + id + " failed", REPLACE_FAILED, e);
        }
        if (!updated) {
            removeOrphan(key);
            throw new ReceiptNotFoundException();
        }
        removeLeftover(current.getObjectKey(), id);
        return get(id);
    }

    /** Deletes the row first, then the image. An image that can't be deleted is only logged. */
    public void delete(UUID id) {
        String key;
        try {
            key = repository.deleteReturningKey(id).orElseThrow(ReceiptNotFoundException::new);
        } catch (DataAccessException e) {
            throw new ReceiptStorageException("Deleting receipt " + id + " failed", DELETE_FAILED, e);
        }
        removeLeftover(key, id);
    }

    public ReceiptCount count(ReceiptFilter filter) {
        try {
            return new ReceiptCount(repository.count(filter));
        } catch (DataAccessException e) {
            throw new ReceiptStorageException("Counting receipts failed", LOAD_FAILED, e);
        }
    }

    public ReceiptPage list(int pageSize, String pageToken, ReceiptFilter filter) {
        if (pageSize < 1) {
            throw new InvalidReceiptException("Page size must be at least 1.");
        }
        int size = Math.min(pageSize, MAX_PAGE_SIZE);
        ReceiptCursor after = pageToken == null ? null : ReceiptCursor.decode(pageToken);
        List<Receipt> rows;
        try {
            rows = repository.findPage(filter, after, size + 1);
        } catch (DataAccessException e) {
            throw new ReceiptStorageException("Listing receipts failed", LOAD_FAILED, e);
        }
        boolean more = rows.size() > size;
        List<Receipt> page = more ? rows.subList(0, size) : rows;
        String next = null;
        if (more) {
            Receipt last = page.get(page.size() - 1);
            next = new ReceiptCursor(last.getUploadedAt(), last.getId()).encode();
        }
        return new ReceiptPage(page.stream().map(ReceiptResponse::of).toList(), next);
    }

    public ReceiptImage image(UUID id) {
        Receipt receipt = find(id);
        byte[] data;
        try {
            data = storage.read(receipt.getObjectKey()).orElse(null);
        } catch (ReceiptStorageException e) {
            throw new ReceiptStorageException(e.getMessage(), LOAD_FAILED, e);
        }
        if (data == null) {
            log.warn("Receipt {} has a row but no image at {}", id, receipt.getObjectKey());
            throw new ReceiptNotFoundException();
        }
        return new ReceiptImage(receipt.getContentType(), data);
    }

    private Receipt find(UUID id) {
        try {
            return repository.findById(id).orElseThrow(ReceiptNotFoundException::new);
        } catch (DataAccessException e) {
            throw new ReceiptStorageException("Looking up receipt " + id + " failed", LOAD_FAILED, e);
        }
    }

    /** The checks shared by upload and replace. Returns the canonical content type. */
    private static String validate(MultipartFile file) {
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
        return contentType;
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }

    private static String objectKey(Instant now, UUID uuid, String contentType) {
        var date = now.atZone(ZoneOffset.UTC);
        return String.format("receipts/%04d/%02d/%s.%s",
                date.getYear(), date.getMonthValue(), uuid, EXTENSIONS.get(contentType));
    }

    /** The receipt no longer points at this image: try to delete it, but never fail the request over it. */
    private void removeLeftover(String key, UUID id) {
        try {
            storage.delete(key);
        } catch (RuntimeException e) {
            log.error("Could not delete old image {} of receipt {}; it is now orphaned", key, id, e);
        }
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
