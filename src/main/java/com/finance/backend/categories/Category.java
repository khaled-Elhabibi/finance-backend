package com.finance.backend.categories;

import java.time.Instant;
import java.util.UUID;

import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * A spending category. {@code archivedAt} set = still shown on old transactions, not offered for new ones.
 * Read only: categories are seeded and changed by migrations, never by the app.
 */
@Entity
@Table(name = "categories")
@Immutable
public class Category {

    @Id
    private UUID id;

    private String slug;

    private String name;

    /** {@code #RRGGBB}, a {@code char(7)} column. */
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(length = 7)
    private String color;

    private String icon;

    private short position;

    private Instant archivedAt;

    protected Category() {
    }

    public UUID getId() {
        return id;
    }

    public String getSlug() {
        return slug;
    }

    public String getName() {
        return name;
    }

    public String getColor() {
        return color;
    }

    public String getIcon() {
        return icon;
    }

    public int getPosition() {
        return position;
    }

    public Instant getArchivedAt() {
        return archivedAt;
    }

    public boolean isArchived() {
        return archivedAt != null;
    }
}
