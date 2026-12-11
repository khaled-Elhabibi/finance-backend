package com.finance.backend.auth;

/** Answered with 409. */
class EmailTakenException extends RuntimeException {

    EmailTakenException() {
        super("An account with this email already exists.");
    }
}
