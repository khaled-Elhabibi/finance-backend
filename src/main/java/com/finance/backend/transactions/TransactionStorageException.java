package com.finance.backend.transactions;

/** The database failed. The message is for the log; the client gets a generic one. */
public class TransactionStorageException extends RuntimeException {

    private final String userMessage;

    public TransactionStorageException(String message, String userMessage, Throwable cause) {
        super(message, cause);
        this.userMessage = userMessage;
    }

    public String userMessage() {
        return userMessage;
    }
}
