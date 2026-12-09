package com.finance.backend.receipts;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

/** Saves receipts to a folder on disk. Default for local development. */
public class LocalReceiptStorage implements ReceiptStorage {

    private final Path root;

    public LocalReceiptStorage(Path root) {
        this.root = root.toAbsolutePath().normalize();
    }

    @Override
    public void store(String key, String contentType, byte[] data) {
        Path target = resolve(key);
        try {
            Files.createDirectories(target.getParent());
            Files.write(target, data);
        } catch (IOException e) {
            throw new ReceiptStorageException("Could not write " + target, e);
        }
    }

    @Override
    public Optional<byte[]> read(String key) {
        Path target = resolve(key);
        if (!Files.isRegularFile(target)) {
            return Optional.empty();
        }
        try {
            return Optional.of(Files.readAllBytes(target));
        } catch (IOException e) {
            throw new ReceiptStorageException("Could not read " + target, e);
        }
    }

    @Override
    public void delete(String key) {
        Path target = resolve(key);
        try {
            Files.deleteIfExists(target);
        } catch (IOException e) {
            throw new ReceiptStorageException("Could not delete " + target, e);
        }
    }

    private Path resolve(String key) {
        Path target = root.resolve(key).normalize();
        if (!target.startsWith(root)) {
            throw new ReceiptStorageException("Key outside storage folder: " + key, null);
        }
        return target;
    }
}
