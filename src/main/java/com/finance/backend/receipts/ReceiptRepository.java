package com.finance.backend.receipts;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

import jakarta.persistence.LockModeType;

/**
 * Every read that returns receipts fetches the transaction each was logged as in the same query: the link is the
 * inverse side of a one-to-one, which Hibernate would otherwise load with one query per receipt.
 */
public interface ReceiptRepository extends JpaRepository<Receipt, UUID> {

    /** Inserts a new receipt now (not at commit), so a constraint violation surfaces here. */
    default void insert(Receipt receipt) {
        saveAndFlush(receipt);
    }

    @Override
    @EntityGraph(attributePaths = "transaction")
    Optional<Receipt> findById(UUID id);

    /** Sets the user's name for the receipt. Returns 0 when there is no receipt with that id. */
    @Transactional
    @Modifying
    @Query("update Receipt r set r.name = :name, r.updatedAt = :at where r.id = :id")
    int updateName(UUID id, String name, Instant at);

    /** Points the receipt at a new image, keeping its id, name and upload date. Returns 0 when the id is unknown. */
    @Transactional
    @Modifying
    @Query("update Receipt r set r.objectKey = :objectKey, r.fileName = :fileName, r.contentType = :contentType,"
            + " r.sizeBytes = :sizeBytes, r.updatedAt = :at, r.imageReplacedAt = :at where r.id = :id")
    int replaceImage(UUID id, String objectKey, String fileName, String contentType, long sizeBytes, Instant at);

    /**
     * Deletes the row and returns the key of its image, or empty when the id is unknown. The row is locked first,
     * so a photo replaced at the same moment can't change the key between the read and the delete.
     */
    @Transactional
    default Optional<String> deleteReturningKey(UUID id) {
        return findObjectKeyForDelete(id).filter(key -> deleteRow(id) == 1);
    }

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r.objectKey from Receipt r where r.id = :id")
    Optional<String> findObjectKeyForDelete(UUID id);

    /** A bulk delete, so the database's {@code on delete set null} unlinks the transaction. */
    @Modifying
    @Query("delete from Receipt r where r.id = :id")
    int deleteRow(UUID id);

    /** Newest first, filtered by whether each receipt is logged. With a cursor, only receipts strictly after it. */
    default List<Receipt> findPage(ReceiptFilter filter, ReceiptCursor after, int limit) {
        Limit max = Limit.of(limit);
        if (after == null) {
            return switch (filter) {
                case ALL -> findFirstPage(max);
                case LINKED -> findFirstLinkedPage(max);
                case UNLINKED -> findFirstUnlinkedPage(max);
            };
        }
        return switch (filter) {
            case ALL -> findPageAfter(after.uploadedAt(), after.id(), max);
            case LINKED -> findLinkedPageAfter(after.uploadedAt(), after.id(), max);
            case UNLINKED -> findUnlinkedPageAfter(after.uploadedAt(), after.id(), max);
        };
    }

    String LINKED = "exists (select 1 from Transaction t where t.receipt = r)";
    String UNLINKED = "not exists (select 1 from Transaction t where t.receipt = r)";
    String NEWEST_FIRST = " order by r.uploadedAt desc, r.id desc";
    String SELECT = "select r from Receipt r left join fetch r.transaction";
    String AFTER = "(r.uploadedAt, r.id) < (:at, :id)";

    /** How many receipts match the filter. */
    default long count(ReceiptFilter filter) {
        return switch (filter) {
            case ALL -> count();
            case LINKED -> countLinked();
            case UNLINKED -> countUnlinked();
        };
    }

    @Query("select count(r) from Receipt r where " + LINKED)
    long countLinked();

    @Query("select count(r) from Receipt r where " + UNLINKED)
    long countUnlinked();

    @Query(SELECT + NEWEST_FIRST)
    List<Receipt> findFirstPage(Limit limit);

    @Query(SELECT + " where " + AFTER + NEWEST_FIRST)
    List<Receipt> findPageAfter(Instant at, UUID id, Limit limit);

    @Query(SELECT + " where " + LINKED + NEWEST_FIRST)
    List<Receipt> findFirstLinkedPage(Limit limit);

    @Query(SELECT + " where " + LINKED + " and " + AFTER + NEWEST_FIRST)
    List<Receipt> findLinkedPageAfter(Instant at, UUID id, Limit limit);

    @Query(SELECT + " where " + UNLINKED + NEWEST_FIRST)
    List<Receipt> findFirstUnlinkedPage(Limit limit);

    @Query(SELECT + " where " + UNLINKED + " and " + AFTER + NEWEST_FIRST)
    List<Receipt> findUnlinkedPageAfter(Instant at, UUID id, Limit limit);
}
