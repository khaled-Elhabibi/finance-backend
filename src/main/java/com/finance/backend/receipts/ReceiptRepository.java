package com.finance.backend.receipts;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class ReceiptRepository {

    private static final String COLUMNS = "id, object_key, file_name, content_type, size_bytes, uploaded_at";

    private final JdbcClient jdbc;

    public ReceiptRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void insert(Receipt r) {
        jdbc.sql("insert into receipts (" + COLUMNS + ") values (:id, :key, :name, :type, :size, :at)")
                .param("id", r.id())
                .param("key", r.objectKey())
                .param("name", r.fileName())
                .param("type", r.contentType())
                .param("size", r.sizeBytes())
                .param("at", utc(r))
                .update();
    }

    public Optional<Receipt> findById(UUID id) {
        return jdbc.sql("select " + COLUMNS + " from receipts where id = :id")
                .param("id", id)
                .query(ReceiptRepository::map)
                .optional();
    }

    /** Newest first. With a cursor, only receipts strictly after it in that order. */
    public List<Receipt> findPage(ReceiptCursor after, int limit) {
        if (after == null) {
            return jdbc.sql("select " + COLUMNS + " from receipts order by uploaded_at desc, id desc limit :limit")
                    .param("limit", limit)
                    .query(ReceiptRepository::map)
                    .list();
        }
        return jdbc.sql("select " + COLUMNS + " from receipts where (uploaded_at, id) < (:at, :id)"
                        + " order by uploaded_at desc, id desc limit :limit")
                .param("at", after.uploadedAt().atOffset(ZoneOffset.UTC))
                .param("id", after.id())
                .param("limit", limit)
                .query(ReceiptRepository::map)
                .list();
    }

    /** Postgres keeps microseconds and would round the rest; truncate so the stored time is predictable. */
    private static OffsetDateTime utc(Receipt r) {
        return r.uploadedAt().truncatedTo(ChronoUnit.MICROS).atOffset(ZoneOffset.UTC);
    }

    private static Receipt map(ResultSet rs, int row) throws SQLException {
        return new Receipt(
                rs.getObject("id", UUID.class),
                rs.getString("object_key"),
                rs.getString("file_name"),
                rs.getString("content_type"),
                rs.getLong("size_bytes"),
                rs.getObject("uploaded_at", OffsetDateTime.class).toInstant());
    }
}
