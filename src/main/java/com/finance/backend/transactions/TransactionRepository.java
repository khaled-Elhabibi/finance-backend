package com.finance.backend.transactions;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface TransactionRepository extends JpaRepository<Transaction, UUID> {

    /** The id of the transaction already linked to this receipt, if any. */
    @Query("select t.id from Transaction t where t.receipt.id = :receiptId")
    Optional<UUID> findIdByReceiptId(UUID receiptId);

    /**
     * Newest first by transaction date, each with its category. With a cursor, only transactions strictly after it
     * in that order. Items are not fetched here: a collection fetch can't be limited in SQL, see {@link #fetchItems}.
     */
    default List<Transaction> findPage(TransactionCursor after, int limit) {
        return after == null ? findFirstPage(Limit.of(limit))
                : findPageAfter(after.occurredOn(), after.createdAt(), after.id(), Limit.of(limit));
    }

    @Query("select t from Transaction t join fetch t.category"
            + " order by t.occurredOn desc, t.createdAt desc, t.id desc")
    List<Transaction> findFirstPage(Limit limit);

    @Query("select t from Transaction t join fetch t.category"
            + " where (t.occurredOn, t.createdAt, t.id) < (:on, :at, :id)"
            + " order by t.occurredOn desc, t.createdAt desc, t.id desc")
    List<Transaction> findPageAfter(LocalDate on, Instant at, UUID id, Limit limit);

    /**
     * Loads the items of all these transactions in one query, into the same instances. Call in the same database
     * transaction as the query that returned them.
     */
    @Query("select t from Transaction t left join fetch t.items where t in :transactions")
    List<Transaction> fetchItems(Collection<Transaction> transactions);
}
