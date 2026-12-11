package com.finance.backend.auth;

/** Answered with 401. */
class NotSignedInException extends RuntimeException {

    NotSignedInException() {
        super("You're not signed in.");
    }
}
