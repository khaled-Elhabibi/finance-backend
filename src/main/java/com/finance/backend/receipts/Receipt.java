package com.finance.backend.receipts;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import org.springframework.data.domain.Persistable;

import com.finance.backend.transactions.Transaction;

import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToOne;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;

/**
 * A saved receipt: its details in the database and where its image is stored.
 * {@code name} is null until the user renames it; {@code updatedAt} is set by a rename or a photo replacement,
 * {@code imageReplacedAt} only by a photo replacement. {@code transaction} is the one it was logged as, if any:
 * read only (the link is owned by the transaction), and only loaded by the repository queries that fetch it.
 */
@Entity
@Table(name = "receipts")
public class Receipt implements Persistable<UUID> {

    @Id
    private UUID id;

    private String objectKey;

    private String fileName;

    private String contentType;

    private long sizeBytes;

    private Instant uploadedAt;

    private String name;

    private Instant updatedAt;

    private Instant imageReplacedAt;

    @OneToOne(mappedBy = "receipt", fetch = FetchType.LAZY)
    private Transaction transaction;

    /** Ids are assigned here, so Spring Data can't tell a new receipt from its id: without this, save() merges. */
    @Transient
    private boolean isNew = true;

    protected Receipt() {
    }

    /** A receipt as first uploaded: no name and no changes yet. */
    public Receipt(UUID id, String objectKey, String fileName, String contentType, long sizeBytes, Instant uploadedAt) {
        this(id, objectKey, fileName, contentType, sizeBytes, uploadedAt, null, null, null);
    }

    public Receipt(UUID id, String objectKey, String fileName, String contentType, long sizeBytes, Instant uploadedAt,
            String name, Instant updatedAt, Instant imageReplacedAt) {
        this.id = id;
        this.objectKey = objectKey;
        this.fileName = fileName;
        this.contentType = contentType;
        this.sizeBytes = sizeBytes;
        this.uploadedAt = micros(uploadedAt);
        this.name = name;
        this.updatedAt = micros(updatedAt);
        this.imageReplacedAt = micros(imageReplacedAt);
    }

    /** Postgres keeps microseconds and would round the rest; truncate so the stored time is predictable. */
    static Instant micros(Instant at) {
        return at == null ? null : at.truncatedTo(ChronoUnit.MICROS);
    }

    @Override
    public UUID getId() {
        return id;
    }

    public String getObjectKey() {
        return objectKey;
    }

    public String getFileName() {
        return fileName;
    }

    public String getContentType() {
        return contentType;
    }

    public long getSizeBytes() {
        return sizeBytes;
    }

    public Instant getUploadedAt() {
        return uploadedAt;
    }

    public String getName() {
        return name;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public Instant getImageReplacedAt() {
        return imageReplacedAt;
    }

    /** Null when not logged. Only call on a receipt loaded with its transaction (see {@link ReceiptRepository}). */
    public Transaction getTransaction() {
        return transaction;
    }

    @Override
    public boolean isNew() {
        return isNew;
    }

    @PostLoad
    @PostPersist
    void markNotNew() {
        isNew = false;
    }
}
