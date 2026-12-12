package com.finance.backend.transactions;

/** The client's {@code If-Match} names an older version: someone saved the transaction since it was loaded. */
public class TransactionChangedException extends RuntimeException {

    public TransactionChangedException() {
        super("This transaction was changed since you opened it.");
    }
}
