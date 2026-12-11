package com.finance.backend.auth;

import java.io.Serializable;
import java.util.UUID;

import org.springframework.security.core.AuthenticatedPrincipal;

/**
 * Who is signed in, as kept in the session. Only the id: the rest is read from the database, so a later change of
 * name or email shows at once. The name is the id, which Spring Session stores as the session's principal name, so all
 * sessions of one user can be found (FIN-22 signs them out after a password reset).
 */
public record SessionUser(UUID id) implements AuthenticatedPrincipal, Serializable {

    @Override
    public String getName() {
        return id.toString();
    }
}
