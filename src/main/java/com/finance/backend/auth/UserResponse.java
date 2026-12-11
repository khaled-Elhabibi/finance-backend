package com.finance.backend.auth;

import java.util.UUID;

/** A user as the API shows it: never the password hash. */
public record UserResponse(UUID id, String email, String displayName) {

    static UserResponse of(User user) {
        return new UserResponse(user.id(), user.email(), user.displayName());
    }
}
