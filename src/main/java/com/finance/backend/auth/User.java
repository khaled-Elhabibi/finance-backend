package com.finance.backend.auth;

import java.time.Instant;
import java.util.UUID;

/** An account. {@code passwordHash} is null for accounts that only sign in with Google (FIN-21). */
public record User(UUID id, String email, String displayName, String passwordHash, Instant createdAt) {
}
