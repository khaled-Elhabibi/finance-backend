package com.finance.backend.transactions;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.domain.Specification;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.Tuple;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;

/** Spring Data picks this up as the implementation of {@link TransactionQueries} by its name. */
class TransactionQueriesImpl implements TransactionQueries {

    @PersistenceContext
    private EntityManager em;

    @Override
    public List<Transaction> findPage(Specification<Transaction> filter, TransactionCursor after, int limit) {
        CriteriaBuilder cb = em.getCriteriaBuilder();
        CriteriaQuery<Transaction> query = cb.createQuery(Transaction.class);
        Root<Transaction> t = query.from(Transaction.class);
        t.fetch("category", JoinType.INNER);

        Expression<LocalDate> on = t.get("occurredOn");
        Expression<LocalTime> time = sortTime(cb, t);
        Expression<Instant> at = t.get("createdAt");
        Expression<UUID> id = t.get("id");

        List<Predicate> where = new ArrayList<>();
        Predicate filtered = filter.toPredicate(t, query, cb);
        if (filtered != null) {
            where.add(filtered);
        }
        if (after != null) {
            where.add(after(cb, on, time, at, id, after));
        }
        query.select(t)
                .where(where.toArray(Predicate[]::new))
                .orderBy(cb.desc(on), cb.desc(time), cb.desc(at), cb.desc(id));
        return em.createQuery(query).setMaxResults(limit).getResultList();
    }

    @Override
    public List<CurrencyTotal> totalsByCurrency(Specification<Transaction> filter) {
        CriteriaBuilder cb = em.getCriteriaBuilder();
        CriteriaQuery<Tuple> query = cb.createTupleQuery();
        Root<Transaction> t = query.from(Transaction.class);
        Expression<String> currency = t.get("currency");
        Expression<Long> count = cb.count(t);
        Expression<BigDecimal> amount = cb.sum(t.<BigDecimal>get("totalAmount"));

        Predicate filtered = filter.toPredicate(t, query, cb);
        if (filtered != null) {
            query.where(filtered);
        }
        query.multiselect(currency, count, amount).groupBy(currency).orderBy(cb.asc(currency));
        return em.createQuery(query).getResultList().stream()
                .map(row -> new CurrencyTotal(row.get(currency), row.get(count), row.get(amount)))
                .toList();
    }

    @Override
    public List<DayCurrencyTotal> totalsByDay(Specification<Transaction> filter) {
        CriteriaBuilder cb = em.getCriteriaBuilder();
        CriteriaQuery<Tuple> query = cb.createTupleQuery();
        Root<Transaction> t = query.from(Transaction.class);
        Expression<LocalDate> on = t.get("occurredOn");
        Expression<String> currency = t.get("currency");
        Expression<Long> count = cb.count(t);
        Expression<BigDecimal> amount = cb.sum(t.<BigDecimal>get("totalAmount"));

        Predicate filtered = filter.toPredicate(t, query, cb);
        if (filtered != null) {
            query.where(filtered);
        }
        query.multiselect(on, currency, count, amount).groupBy(on, currency).orderBy(cb.desc(on), cb.asc(currency));
        return em.createQuery(query).getResultList().stream()
                .map(row -> new DayCurrencyTotal(row.get(on), row.get(currency), row.get(count), row.get(amount)))
                .toList();
    }

    /**
     * The time of day, or midnight when unknown. The literal is sent as text and cast in SQL, so the JDBC time zone
     * setting can't shift it (see {@link Transaction}'s {@code occurredTime}).
     */
    private static Expression<LocalTime> sortTime(CriteriaBuilder cb, Root<Transaction> t) {
        return cb.coalesce(t.<LocalTime>get("occurredTime"), time(cb, LocalTime.MIDNIGHT));
    }

    private static Expression<LocalTime> time(CriteriaBuilder cb, LocalTime value) {
        return cb.literal(value.toString()).cast(LocalTime.class);
    }

    /**
     * Strictly after the cursor in newest-first order: {@code (on, time, at, id) < cursor}, spelled out field by
     * field as the Criteria API has no row comparison.
     */
    private static Predicate after(CriteriaBuilder cb, Expression<LocalDate> on, Expression<LocalTime> time,
            Expression<Instant> at, Expression<UUID> id, TransactionCursor c) {
        Expression<LocalTime> cursorTime = time(cb, c.sortTime());
        return cb.or(cb.lessThan(on, c.occurredOn()),
                cb.and(cb.equal(on, c.occurredOn()), cb.or(cb.lessThan(time, cursorTime),
                        cb.and(cb.equal(time, cursorTime), cb.or(cb.lessThan(at, c.createdAt()),
                                cb.and(cb.equal(at, c.createdAt()), cb.lessThan(id, c.id())))))));
    }
}
