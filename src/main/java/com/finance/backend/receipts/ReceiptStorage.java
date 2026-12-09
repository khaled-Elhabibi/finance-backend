package com.finance.backend.receipts;

/** Where receipt images are kept. Implementations throw {@link ReceiptStorageException} on failure. */
public interface ReceiptStorage {

    void store(String key, String contentType, byte[] data);
}
