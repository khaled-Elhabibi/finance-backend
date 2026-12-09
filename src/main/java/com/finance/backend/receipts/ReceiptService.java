package com.finance.backend.receipts;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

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

    private final ReceiptStorage storage;
    private final Clock clock;

    public ReceiptService(ReceiptStorage storage, Clock clock) {
        this.storage = storage;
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
        Instant now = clock.instant();
        var date = now.atZone(ZoneOffset.UTC);
        String key = String.format("receipts/%04d/%02d/%s.%s",
                date.getYear(), date.getMonthValue(), id, EXTENSIONS.get(contentType));

        storage.store(key, contentType, readBytes(file));
        return new ReceiptResponse(id, file.getOriginalFilename(), contentType, file.getSize(), now);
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
