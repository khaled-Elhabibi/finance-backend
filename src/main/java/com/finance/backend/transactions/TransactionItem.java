package com.finance.backend.transactions;

import java.math.BigDecimal;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** A line on a transaction; {@code position} keeps the order the user entered them in. Saved with its transaction. */
@Entity
@Table(name = "transaction_items")
public class TransactionItem {

    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "transaction_id")
    private Transaction transaction;

    private short position;

    private String name;

    @Column(precision = 10, scale = 3)
    private BigDecimal quantity;

    @Column(precision = 12, scale = 2)
    private BigDecimal unitPrice;

    protected TransactionItem() {
    }

    TransactionItem(UUID id, Transaction transaction, int position, String name, BigDecimal quantity,
            BigDecimal unitPrice) {
        this.id = id;
        this.transaction = transaction;
        this.position = (short) position;
        this.name = name;
        this.quantity = quantity;
        this.unitPrice = unitPrice;
    }

    public UUID getId() {
        return id;
    }

    public int getPosition() {
        return position;
    }

    public String getName() {
        return name;
    }

    public BigDecimal getQuantity() {
        return quantity;
    }

    public BigDecimal getUnitPrice() {
        return unitPrice;
    }
}
