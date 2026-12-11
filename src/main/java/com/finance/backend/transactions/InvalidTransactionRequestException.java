package com.finance.backend.transactions;

/** A bad request that isn't about one form field, such as a broken page token. */
public class InvalidTransactionRequestException extends RuntimeException {

    public InvalidTransactionRequestException(String message) {
        super(message);
    }
}
