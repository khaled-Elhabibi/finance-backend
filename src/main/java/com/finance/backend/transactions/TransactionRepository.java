package com.finance.backend.transactions;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import jakarta.persistence.LockModeType;

public interface TransactionRepository extends JpaRepository<Transaction, UUID> {

    /** The id of the transaction already linked to this receipt, if any. */
    @Query("select t.id from Transaction t where t.receipt.id = :receiptId")
    Optional<UUID> findIdByReceiptId(UUID receiptId);

    /**
     * Newest first by transaction date, then time of day (an unknown time sorts as midnight, see
     * {@link TransactionCursor#sortTime}), each with its category, dated within the range. With a cursor, only
     * transactions strictly after it in that order. Items are not fetched here: a collection fetch can't be limited
     * in SQL, see {@link #fetchItems}.
     */
    default List<Transaction> findPage(TransactionCursor after, DateRange range, int limit) {
        return after == null ? findFirstPage(range.fromOrMin(), range.toOrMax(), Limit.of(limit))
                : findPageAfter(range.fromOrMin(), range.toOrMax(), after.occurredOn(), after.sortTime().toString(), after.createdAt(),
                        after.id(),
                        Limit.of(limit));
    }

    @Query("select t from Transaction t join fetch t.category"
            + " where t.occurredOn between :from and :to"
            + " order by t.occurredOn desc, coalesce(t.occurredTime, cast('00:00' as LocalTime)) desc, t.createdAt desc,"
            + " t.id desc")
    List<Transaction> findFirstPage(LocalDate from, LocalDate to, Limit limit);

    @Query("select t from Transaction t join fetch t.category"
            + " where t.occurredOn between :from and :to"
            + " and (t.occurredOn, coalesce(t.occurredTime, cast('00:00' as LocalTime)), t.createdAt, t.id)"
            + " < (:on, cast(:time as LocalTime), :at, :id)"
            + " order by t.occurredOn desc, coalesce(t.occurredTime, cast('00:00' as LocalTime)) desc, t.createdAt desc,"
            + " t.id desc")
    /** {@code time} is {@code "HH:mm"}: sent as text so the JDBC time zone setting can't shift it. */
    List<Transaction> findPageAfter(LocalDate from, LocalDate to, LocalDate on, String time, Instant at, UUID id,
            Limit limit);

    /** The sum and count of one currency's transactions. */
    interface CurrencyTotal {
        String getCurrency();

        long getCount();

        BigDecimal getAmount();
    }

    /** Per currency, ordered by code: how many transactions fall in the inclusive range, and what they add up to. */
    @Query("select t.currency as currency, count(t) as count, sum(t.totalAmount) as amount from Transaction t"
            + " where t.occurredOn between :from and :to group by t.currency order by t.currency")
    List<CurrencyTotal> totalsByCurrency(LocalDate from, LocalDate to);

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
