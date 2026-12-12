package com.finance.backend.transactions;

/** No transaction with that id (or not a valid id at all). */
public class TransactionNotFoundException extends RuntimeException {

    public TransactionNotFoundException() {
        super("Transaction not found.");
    }
}
