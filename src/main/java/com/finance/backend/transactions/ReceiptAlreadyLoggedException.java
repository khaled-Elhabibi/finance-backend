package com.finance.backend.transactions;

import java.util.UUID;

/** The receipt already has a transaction: one per receipt. */
public class ReceiptAlreadyLoggedException extends RuntimeException {

    private final UUID transactionId;

    public ReceiptAlreadyLoggedException(UUID transactionId) {
        super("This receipt already has a transaction.");
        this.transactionId = transactionId;
    }

    public UUID transactionId() {
        return transactionId;
    }
}
