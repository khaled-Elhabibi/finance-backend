package com.finance.backend.categories;

import java.time.Instant;
import java.util.UUID;

/** A spending category. {@code archivedAt} set = still shown on old transactions, not offered for new ones. */
public record Category(UUID id, String slug, String name, String color, String icon, int position,
        Instant archivedAt) {

    public boolean archived() {
        return archivedAt != null;
    }
}
