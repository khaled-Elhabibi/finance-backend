package com.finance.backend.auth;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/** The sign-up rules from FIN-18. The frontend checks the same ones (src/auth/validateSignup.ts). */
final class SignupValidator {

    static final int MAX_EMAIL = 254;
    static final int MAX_NAME = 80;
    static final int MIN_PASSWORD = 10;
    static final int MAX_PASSWORD = 128;

    /** Something@something.tld with no spaces and a single @. Deliberately loose: only a sent email proves an address. */
    private static final Pattern EMAIL = Pattern.compile("^[^\\s@]+@[^\\s@.]+(\\.[^\\s@.]+)+$");

    private SignupValidator() {
    }

    /** Throws {@link InvalidSignupException} with a message per wrong field. */
    static ValidSignup validate(SignupRequest request) {
        Map<String, String> errors = new LinkedHashMap<>();

        String email = request.email() == null ? "" : request.email().strip().toLowerCase(Locale.ROOT);
        if (email.isEmpty()) {
            errors.put("email", "Enter your email.");
        } else if (length(email) > MAX_EMAIL || !EMAIL.matcher(email).matches()) {
            errors.put("email", "Enter a valid email address.");
        }

        String password = request.password() == null ? "" : request.password();
        if (password.isEmpty()) {
            errors.put("password", "Enter a password.");
        } else if (length(password) < MIN_PASSWORD) {
            errors.put("password", "Use at least " + MIN_PASSWORD + " characters.");
        } else if (length(password) > MAX_PASSWORD) {
            errors.put("password", "Use at most " + MAX_PASSWORD + " characters.");
        }

        String name = request.displayName() == null ? "" : request.displayName().strip();
        if (name.isEmpty()) {
            errors.put("displayName", "Enter your name.");
        } else if (length(name) > MAX_NAME) {
            errors.put("displayName", "Use at most " + MAX_NAME + " characters.");
        }

        if (!errors.isEmpty()) {
            throw new InvalidSignupException(errors);
        }
        return new ValidSignup(email, password, name);
    }

    /** Characters as people count them, so an emoji is one, not two UTF-16 units. */
    private static int length(String s) {
        return s.codePointCount(0, s.length());
    }
}
