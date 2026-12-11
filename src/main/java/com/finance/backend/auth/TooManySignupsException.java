package com.finance.backend.auth;

import java.time.Duration;

/** Answered with 429 and Retry-After. */
class TooManySignupsException extends RuntimeException {

    private final Duration retryAfter;

    TooManySignupsException(Duration retryAfter) {
        super("Too many sign-ups from your network. Try again later.");
        this.retryAfter = retryAfter;
    }

    Duration retryAfter() {
        return retryAfter;
    }
}
