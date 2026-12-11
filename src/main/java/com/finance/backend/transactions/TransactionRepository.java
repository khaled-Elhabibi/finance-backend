package com.finance.backend.transactions;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class TransactionRepository {

    private static final String COLUMNS = "id, occurred_on, merchant, total_amount, currency, category_id, note,"
            + " receipt_id, source, created_at, updated_at";
    private static final String ORDER = " order by occurred_on desc, created_at desc, id desc";

    private final JdbcClient jdbc;

    public TransactionRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Inserts the transaction and its items. Call inside a database transaction. */
    public void insert(Transaction t, List<TransactionItem> items) {
        jdbc.sql("insert into transactions (" + COLUMNS + ") values (:id, :on, :merchant, :total, :currency,"
                        + " :category, :note, :receipt, :source, :created, :updated)")
                .param("id", t.id())
                .param("on", t.occurredOn())
                .param("merchant", t.merchant())
                .param("total", t.totalAmount())
                .param("currency", t.currency())
                .param("category", t.categoryId())
                .param("note", t.note())
                .param("receipt", t.receiptId())
                .param("source", t.source())
                .param("created", utc(t.createdAt()))
                .param("updated", utc(t.updatedAt()))
                .update();
        for (TransactionItem item : items) {
            jdbc.sql("insert into transaction_items (id, transaction_id, position, name, quantity, unit_price)"
                            + " values (:id, :tx, :position, :name, :quantity, :price)")
                    .param("id", item.id())
                    .param("tx", item.transactionId())
                    .param("position", item.position())
                    .param("name", item.name())
                    .param("quantity", item.quantity())
                    .param("price", item.unitPrice())
                    .update();
        }
    }

    public Optional<Transaction> findById(UUID id) {
        return jdbc.sql("select " + COLUMNS + " from transactions where id = :id")
                .param("id", id)
                .query(TransactionRepository::map)
                .optional();
    }

    /** The id of the transaction already linked to this receipt, if any. */
    public Optional<UUID> findIdByReceipt(UUID receiptId) {
        return jdbc.sql("select id from transactions where receipt_id = :receipt")
                .param("receipt", receiptId)
                .query(UUID.class)
                .optional();
    }

    public boolean receiptExists(UUID receiptId) {
        return jdbc.sql("select exists (select 1 from receipts where id = :id)")
                .param("id", receiptId)
                .query(Boolean.class)
                .single();
    }

    /** Newest first by transaction date. With a cursor, only transactions strictly after it in that order. */
    public List<Transaction> findPage(TransactionCursor after, int limit) {
        if (after == null) {
            return jdbc.sql("select " + COLUMNS + " from transactions" + ORDER + " limit :limit")
                    .param("limit", limit)
                    .query(TransactionRepository::map)
                    .list();
        }
        return jdbc.sql("select " + COLUMNS + " from transactions where (occurred_on, created_at, id) < (:on, :at, :id)"
                        + ORDER + " limit :limit")
                .param("on", after.occurredOn())
                .param("at", utc(after.createdAt()))
                .param("id", after.id())
                .param("limit", limit)
                .query(TransactionRepository::map)
                .list();
    }

    /** Items of these transactions, grouped by transaction, each list in entry order. */
    public Map<UUID, List<TransactionItem>> itemsFor(Collection<UUID> transactionIds) {
        if (transactionIds.isEmpty()) {
            return Map.of();
        }
        return jdbc.sql("select id, transaction_id, position, name, quantity, unit_price from transaction_items"
                        + " where transaction_id in (:ids) order by transaction_id, position")
                .param("ids", transactionIds)
                .query((rs, row) -> new TransactionItem(
                        rs.getObject("id", UUID.class),
                        rs.getObject("transaction_id", UUID.class),
                        rs.getInt("position"),
                        rs.getString("name"),
                        rs.getBigDecimal("quantity"),
                        rs.getBigDecimal("unit_price")))
                .list()
                .stream()
                .collect(Collectors.groupingBy(TransactionItem::transactionId));
    }

    private static OffsetDateTime utc(Instant at) {
        return at.atOffset(ZoneOffset.UTC);
    }

    private static Transaction map(ResultSet rs, int row) throws SQLException {
        return new Transaction(
                rs.getObject("id", UUID.class),
                rs.getObject("occurred_on", LocalDate.class),
                rs.getString("merchant"),
                rs.getBigDecimal("total_amount"),
                rs.getString("currency"),
                rs.getObject("category_id", UUID.class),
                rs.getString("note"),
                rs.getObject("receipt_id", UUID.class),
                rs.getString("source"),
                rs.getObject("created_at", OffsetDateTime.class).toInstant(),
                rs.getObject("updated_at", OffsetDateTime.class).toInstant());
    }
}
