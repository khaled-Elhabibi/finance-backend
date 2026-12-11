package com.finance.backend.receipts;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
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

    private static final String INSERT_COLUMNS = "id, object_key, file_name, content_type, size_bytes, uploaded_at";
    /** A receipt row with the transaction it was logged as, if any. */
    private static final String SELECT = "select r.id, r.object_key, r.file_name, r.content_type, r.size_bytes,"
            + " r.uploaded_at, r.name, r.updated_at, r.image_replaced_at,"
            + " t.id as tx_id, t.total_amount as tx_total, t.currency as tx_currency"
            + " from receipts r left join transactions t on t.receipt_id = r.id";

    private final JdbcClient jdbc;

    public ReceiptRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void insert(Receipt r) {
        jdbc.sql("insert into receipts (" + INSERT_COLUMNS + ") values (:id, :key, :name, :type, :size, :at)")
                .param("id", r.id())
                .param("key", r.objectKey())
                .param("name", r.fileName())
                .param("type", r.contentType())
                .param("size", r.sizeBytes())
                .param("at", utc(r))
                .update();
    }

    public Optional<Receipt> findById(UUID id) {
        return jdbc.sql(SELECT + " where r.id = :id")
                .param("id", id)
                .query(ReceiptRepository::map)
                .optional();
    }

    /** Sets the user's name for the receipt. False when there is no receipt with that id. */
    public boolean updateName(UUID id, String name, Instant at) {
        return jdbc.sql("update receipts set name = :name, updated_at = :at where id = :id")
                .param("id", id)
                .param("name", name)
                .param("at", utc(at))
                .update() == 1;
    }

    /** Points the receipt at a new image, keeping its id, name and upload date. False when the id is unknown. */
    public boolean replaceImage(UUID id, String objectKey, String fileName, String contentType, long sizeBytes,
            Instant at) {
        return jdbc.sql("update receipts set object_key = :key, file_name = :name, content_type = :type,"
                        + " size_bytes = :size, updated_at = :at, image_replaced_at = :at where id = :id")
                .param("id", id)
                .param("key", objectKey)
                .param("name", fileName)
                .param("type", contentType)
                .param("size", sizeBytes)
                .param("at", utc(at))
                .update() == 1;
    }

    /** Deletes the row and returns the key of its image, or empty when the id is unknown. */
    public Optional<String> deleteReturningKey(UUID id) {
        return jdbc.sql("delete from receipts where id = :id returning object_key")
                .param("id", id)
                .query(String.class)
                .optional();
    }

    /** Newest first. With a cursor, only receipts strictly after it in that order. */
    public List<Receipt> findPage(ReceiptCursor after, int limit) {
        if (after == null) {
            return jdbc.sql(SELECT + " order by r.uploaded_at desc, r.id desc limit :limit")
                    .param("limit", limit)
                    .query(ReceiptRepository::map)
                    .list();
        }
        return jdbc.sql(SELECT + " where (r.uploaded_at, r.id) < (:at, :id)"
                        + " order by r.uploaded_at desc, r.id desc limit :limit")
                .param("at", after.uploadedAt().atOffset(ZoneOffset.UTC))
                .param("id", after.id())
                .param("limit", limit)
                .query(ReceiptRepository::map)
                .list();
    }

    /** Postgres keeps microseconds and would round the rest; truncate so the stored time is predictable. */
    private static OffsetDateTime utc(Receipt r) {
        return utc(r.uploadedAt());
    }

    private static OffsetDateTime utc(Instant at) {
        return at.truncatedTo(ChronoUnit.MICROS).atOffset(ZoneOffset.UTC);
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }

    private static Receipt map(ResultSet rs, int row) throws SQLException {
        return new Receipt(
                rs.getObject("id", UUID.class),
                rs.getString("object_key"),
                rs.getString("file_name"),
                rs.getString("content_type"),
                rs.getLong("size_bytes"),
                rs.getObject("uploaded_at", OffsetDateTime.class).toInstant(),
                rs.getString("name"),
                instant(rs, "updated_at"),
                instant(rs, "image_replaced_at"),
                linked(rs));
    }

    private static LinkedTransaction linked(ResultSet rs) throws SQLException {
        UUID id = rs.getObject("tx_id", UUID.class);
        return id == null ? null
                : new LinkedTransaction(id, rs.getBigDecimal("tx_total"), rs.getString("tx_currency"));
    }
}
