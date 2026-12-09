package com.finance.backend.receipts;

import java.util.Optional;

/** Where receipt images are kept. Implementations throw {@link ReceiptStorageException} on failure. */
public interface ReceiptStorage {

    void store(String key, String contentType, byte[] data);

    /** The image bytes, or empty when nothing is stored under the key. */
    Optional<byte[]> read(String key);

    /** Removes the image. Deleting a key that doesn't exist does nothing. */
    void delete(String key);
}
