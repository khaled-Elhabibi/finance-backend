package com.finance.backend.transactions;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import org.hibernate.annotations.JdbcType;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.hibernate.type.descriptor.jdbc.LocalTimeJdbcType;
import org.springframework.data.domain.Persistable;

import com.finance.backend.categories.Category;
import com.finance.backend.receipts.Receipt;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OneToOne;
import jakarta.persistence.OrderBy;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;

/** A saved transaction. Money is exact ({@code BigDecimal}, scale 2). */
@Entity
@Table(name = "transactions")
public class Transaction implements Persistable<UUID> {

    @Id
    private UUID id;

    private LocalDate occurredOn;

    /**
     * Wall-clock time of day, whole minutes; null when unknown. Bound as a plain {@code LocalTime}: the default
     * binding shifts it by the JVM's offset from {@code hibernate.jdbc.time_zone}, so 14:32 would be stored as 12:32
     * on a server running at UTC+2.
     */
    @JdbcType(LocalTimeJdbcType.class)
    private LocalTime occurredTime;

    private String merchant;

    @Column(precision = 12, scale = 2)
    private BigDecimal totalAmount;

    /** ISO 4217 code, a {@code char(3)} column. */
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(length = 3)
    private String currency;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "category_id")
    private Category category;

    private String note;

    /** At most one transaction per receipt (unique key). Deleting the receipt sets this to null in the database. */
    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "receipt_id", unique = true)
    private Receipt receipt;

    private String source;

    private Instant createdAt;

    private Instant updatedAt;

    @OneToMany(mappedBy = "transaction", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("position")
    private List<TransactionItem> items = new ArrayList<>();

    /** Ids are assigned here, so Spring Data can't tell a new transaction from its id: without this, save() merges. */
    @Transient
    private boolean isNew = true;

    protected Transaction() {
    }

    public Transaction(UUID id, LocalDate occurredOn, LocalTime occurredTime, String merchant, BigDecimal totalAmount, String currency,
            Category category, String note, Receipt receipt, String source, Instant createdAt, Instant updatedAt) {
        this.id = id;
        this.occurredOn = occurredOn;
        this.occurredTime = occurredTime;
        this.merchant = merchant;
        this.totalAmount = totalAmount;
        this.currency = currency;
        this.category = category;
        this.note = note;
        this.receipt = receipt;
        this.source = source;
        this.createdAt = createdAt.truncatedTo(ChronoUnit.MICROS);
        this.updatedAt = updatedAt.truncatedTo(ChronoUnit.MICROS);
    }

    /**
     * Replaces everything the user can edit. {@code source}, {@code createdAt} and the id stay. Items are not touched
     * here: see {@link #clearItems()}.
     */
    public void update(LocalDate occurredOn, LocalTime occurredTime, String merchant, BigDecimal totalAmount, String currency,
            Category category, String note, Receipt receipt, Instant updatedAt) {
        this.occurredOn = occurredOn;
        this.occurredTime = occurredTime;
        this.merchant = merchant;
        this.totalAmount = totalAmount;
        this.currency = currency;
        this.category = category;
        this.note = note;
        this.receipt = receipt;
        this.updatedAt = updatedAt.truncatedTo(ChronoUnit.MICROS);
    }

    /**
     * Removes every line (orphan removal deletes the rows). Flush before adding new ones: Hibernate inserts before it
     * deletes, and the new lines reuse the old positions, which are unique per transaction.
     */
    public void clearItems() {
        items.clear();
    }

    /** Adds a line after the existing ones. */
    public void addItem(UUID itemId, String name, BigDecimal quantity, BigDecimal unitPrice) {
        items.add(new TransactionItem(itemId, this, items.size(), name, quantity, unitPrice));
    }

    @Override
    public UUID getId() {
        return id;
    }

    public LocalDate getOccurredOn() {
        return occurredOn;
    }

    /** Null when the time is unknown. */
    public LocalTime getOccurredTime() {
        return occurredTime;
    }

    public String getMerchant() {
        return merchant;
    }

    public BigDecimal getTotalAmount() {
        return totalAmount;
    }

    public String getCurrency() {
        return currency;
    }

    public Category getCategory() {
        return category;
    }

    public String getNote() {
        return note;
    }

    /** The linked receipt (possibly an unloaded proxy), or null. */
    public Receipt getReceipt() {
        return receipt;
    }

    /** The linked receipt's id, read from the proxy without loading the receipt. */
    public UUID getReceiptId() {
        return receipt == null ? null : receipt.getId();
    }

    public String getSource() {
        return source;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    /** In entry order. */
    public List<TransactionItem> getItems() {
        return Collections.unmodifiableList(items);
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
