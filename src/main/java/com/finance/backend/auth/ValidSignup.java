package com.finance.backend.auth;

/** A sign-up that passed {@link SignupValidator}: email trimmed and lower-cased, name trimmed. */
record ValidSignup(String email, String password, String displayName) {

    @Override
    public String toString() {
        return "ValidSignup[email=" + email + ", displayName=" + displayName + "]";
    }
}
