package com.finance.backend.categories;

import java.util.UUID;

/** {@code icon} is a key into the frontend's icon set; {@code color} is {@code #RRGGBB}. */
public record CategoryResponse(UUID id, String slug, String name, String color, String icon) {

    public static CategoryResponse of(Category c) {
        return new CategoryResponse(c.id(), c.slug(), c.name(), c.color(), c.icon());
    }
}
