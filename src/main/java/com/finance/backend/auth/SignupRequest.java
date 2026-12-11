package com.finance.backend.auth;

public record SignupRequest(String email, String password, String displayName) {

    /** Never prints the password. */
    @Override
    public String toString() {
        return "SignupRequest[email=" + email + ", displayName=" + displayName + "]";
    }
}
