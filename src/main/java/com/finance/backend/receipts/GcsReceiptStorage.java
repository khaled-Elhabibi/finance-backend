package com.finance.backend.receipts;

import java.util.Optional;

import com.google.cloud.storage.BlobId;
import com.google.cloud.storage.BlobInfo;
import com.google.cloud.storage.Storage;
import com.google.cloud.storage.StorageException;

/** Saves receipts to a Google Cloud Storage bucket. */
public class GcsReceiptStorage implements ReceiptStorage {

    private final Storage storage;
    private final String bucket;

    public GcsReceiptStorage(Storage storage, String bucket) {
        this.storage = storage;
        this.bucket = bucket;
    }

    @Override
    public void store(String key, String contentType, byte[] data) {
        BlobInfo blob = BlobInfo.newBuilder(BlobId.of(bucket, key)).setContentType(contentType).build();
        try {
            // Keys contain a random UUID, so a new receipt never replaces an existing object.
            storage.create(blob, data);
        } catch (StorageException e) {
            throw new ReceiptStorageException("Could not upload gs://" + bucket + "/" + key, e);
        }
    }

    @Override
    public Optional<byte[]> read(String key) {
        try {
            return Optional.of(storage.readAllBytes(BlobId.of(bucket, key)));
        } catch (StorageException e) {
            if (e.getCode() == 404) {
                return Optional.empty();
            }
            throw new ReceiptStorageException("Could not read gs://" + bucket + "/" + key, e);
        }
    }

    @Override
    public void delete(String key) {
        try {
            storage.delete(BlobId.of(bucket, key));
        } catch (StorageException e) {
            throw new ReceiptStorageException("Could not delete gs://" + bucket + "/" + key, e);
        }
    }
}
