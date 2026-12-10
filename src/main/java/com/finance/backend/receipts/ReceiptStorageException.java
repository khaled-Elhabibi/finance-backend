package com.finance.backend.receipts;

/** Saving or loading receipts failed. {@link #userMessage()} is safe to show to the user. */
public class ReceiptStorageException extends RuntimeException {

    private final String userMessage;

    public ReceiptStorageException(String message, Throwable cause) {
        this(message, "Could not save the receipt.", cause);
    }

    public ReceiptStorageException(String message, String userMessage, Throwable cause) {
        super(message, cause);
        this.userMessage = userMessage;
    }

    public String userMessage() {
        return userMessage;
    }
}
