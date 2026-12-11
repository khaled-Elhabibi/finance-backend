package com.finance.backend.auth;

/** Answered with 403 while {@code app.auth.signup-enabled} is false. */
class SignupClosedException extends RuntimeException {

    SignupClosedException() {
        super("Sign-up is closed for now.");
    }
}
