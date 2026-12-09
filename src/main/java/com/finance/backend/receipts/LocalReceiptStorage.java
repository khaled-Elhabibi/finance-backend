package com.finance.backend.receipts;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Saves receipts to a folder on disk. Default for local development. */
public class LocalReceiptStorage implements ReceiptStorage {

    private final Path root;

    public LocalReceiptStorage(Path root) {
        this.root = root.toAbsolutePath().normalize();
    }

    @Override
    public void store(String key, String contentType, byte[] data) {
        Path target = root.resolve(key).normalize();
        if (!target.startsWith(root)) {
            throw new ReceiptStorageException("Key outside storage folder: " + key, null);
        }
        try {
            Files.createDirectories(target.getParent());
            Files.write(target, data);
        } catch (IOException e) {
            throw new ReceiptStorageException("Could not write " + target, e);
        }
    }
}
