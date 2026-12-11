package com.finance.backend.transactions;

import java.util.Map;

/** One or more fields are invalid. Keys are request field names, e.g. {@code merchant} or {@code items[0].name}. */
public class TransactionValidationException extends RuntimeException {

    private final Map<String, String> fieldErrors;

    public TransactionValidationException(Map<String, String> fieldErrors) {
        super("Check the highlighted fields.");
        this.fieldErrors = Map.copyOf(fieldErrors);
    }

    public Map<String, String> fieldErrors() {
        return fieldErrors;
    }
}
