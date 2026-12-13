package com.finance.backend.transactions;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import jakarta.persistence.LockModeType;

/**
 * Lists and totals filter with a {@code Specification} (see {@link TransactionSpecifications}); paging and totals are
 * in {@link TransactionQueries}.
 */
public interface TransactionRepository
        extends JpaRepository<Transaction, UUID>, JpaSpecificationExecutor<Transaction>, TransactionQueries {

    /** The id of the transaction already linked to this receipt, if any. */
    @Query("select t.id from Transaction t where t.receipt.id = :receiptId")
    Optional<UUID> findIdByReceiptId(UUID receiptId);

    /** One transaction with its category and items, for the detail screen. */
    @Query("select t from Transaction t join fetch t.category left join fetch t.items where t.id = :id")
    Optional<Transaction> findWithDetails(UUID id);

    /**
     * Locks the row until the database transaction ends, so two edits can't both pass the version check and the
     * second silently overwrite the first.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from Transaction t where t.id = :id")
    Optional<Transaction> findForUpdate(UUID id);

    /**
     * Loads the items of all these transactions in one query, into the same instances. Call in the same database
     * transaction as the query that returned them.
     */
    @Query("select t from Transaction t left join fetch t.items where t in :transactions")
    List<Transaction> fetchItems(Collection<Transaction> transactions);
}
