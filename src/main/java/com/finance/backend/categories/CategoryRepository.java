package com.finance.backend.categories;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class CategoryRepository {

    private static final String COLUMNS = "id, slug, name, color, icon, position, archived_at";

    private final JdbcClient jdbc;

    public CategoryRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** The categories offered for new transactions, in picker order. */
    public List<Category> findActive() {
        return jdbc.sql("select " + COLUMNS + " from categories where archived_at is null order by position, name")
                .query(CategoryRepository::map)
                .list();
    }

    public Optional<Category> findById(UUID id) {
        return jdbc.sql("select " + COLUMNS + " from categories where id = :id")
                .param("id", id)
                .query(CategoryRepository::map)
                .optional();
    }

    /** Archived ones included: old transactions still show theirs. */
    public Map<UUID, Category> findByIds(Collection<UUID> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        return jdbc.sql("select " + COLUMNS + " from categories where id in (:ids)")
                .param("ids", ids)
                .query(CategoryRepository::map)
                .list()
                .stream()
                .collect(Collectors.toMap(Category::id, Function.identity()));
    }

    private static Category map(ResultSet rs, int row) throws SQLException {
        OffsetDateTime archived = rs.getObject("archived_at", OffsetDateTime.class);
        return new Category(
                rs.getObject("id", UUID.class),
                rs.getString("slug"),
                rs.getString("name"),
                rs.getString("color"),
                rs.getString("icon"),
                rs.getInt("position"),
                archived == null ? null : archived.toInstant());
    }
}
