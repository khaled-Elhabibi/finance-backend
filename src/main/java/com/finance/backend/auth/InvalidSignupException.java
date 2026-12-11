package com.finance.backend.auth;

import java.util.Map;

/** Answered with 400 and a message per field. */
class InvalidSignupException extends RuntimeException {

    private final transient Map<String, String> fieldErrors;

    InvalidSignupException(Map<String, String> fieldErrors) {
        super("Check the highlighted fields.");
        this.fieldErrors = Map.copyOf(fieldErrors);
    }

    Map<String, String> fieldErrors() {
        return fieldErrors;
    }
}
