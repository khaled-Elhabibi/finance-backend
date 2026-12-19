package com.finance.backend.transactions;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import com.finance.backend.categories.Category;
import com.finance.backend.categories.CategoryRepository;
import com.finance.backend.receipts.Receipt;
import com.finance.backend.receipts.ReceiptRepository;
import com.finance.backend.transactions.NewTransaction.NewItem;

@Service
public class TransactionService {

    static final int MAX_PAGE_SIZE = 100;
    static final String SOURCE_MANUAL = "manual";
    private static final String SAVE_FAILED = "Could not save the transaction.";
    private static final String LOAD_FAILED = "Could not load transactions.";
    private static final String DELETE_FAILED = "Could not delete the transaction.";

    private final TransactionRepository repository;
    private final CategoryRepository categories;
    private final ReceiptRepository receipts;
    private final TransactionValidator validator;
    private final TransactionTemplate tx;
    private final TransactionTemplate readOnlyTx;
    private final Clock clock;

    public TransactionService(TransactionRepository repository, CategoryRepository categories,
            ReceiptRepository receipts, TransactionValidator validator, TransactionTemplate tx, Clock clock) {
        this.repository = repository;
        this.categories = categories;
        this.receipts = receipts;
        this.validator = validator;
        this.tx = tx;
        this.readOnlyTx = new TransactionTemplate(tx.getTransactionManager());
        this.readOnlyTx.setReadOnly(true);
        this.clock = clock;
    }

    /**
     * Saves a hand-entered transaction ({@code source = manual}; clients can't choose it). The receipt's unique
     * constraint settles two saves for the same receipt arriving together: the second gets a 409.
     */
    public TransactionResponse create(CreateTransactionRequest request) {
        NewTransaction input = validator.validate(request);
        try {
            Transaction saved;
            try {
                saved = tx.execute(status -> repository.saveAndFlush(newTransaction(input)));
            } catch (DataIntegrityViolationException e) {
                // Lost a race with another save for the same receipt (the only unique key a client can hit).
                throw alreadyLogged(input.receiptId(), e);
            }
            return TransactionResponse.of(saved);
        } catch (DataAccessException e) {
            throw new TransactionStorageException("Saving a transaction failed", SAVE_FAILED, e);
        }
    }

    /** Call in a database transaction: the category and receipt it points at are read in it. */
    private Transaction newTransaction(NewTransaction input) {
        Category category = checkReferences(input);
        Receipt receipt = input.receiptId() == null ? null : receipts.getReferenceById(input.receiptId());
        Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
        Transaction transaction = new Transaction(UUID.randomUUID(), input.occurredOn(), input.occurredTime(),
                input.merchant(), input.totalAmount(), input.currency(), category, input.note(), receipt, SOURCE_MANUAL,
                now, now);
        for (NewItem item : input.items()) {
            transaction.addItem(UUID.randomUUID(), item.name(), item.quantity(), item.unitPrice());
        }
        return transaction;
    }

    /**
     * Two queries per page whatever its size: the transactions with their categories, then all their items. Only
     * transactions matching the filter; send the same filter with each page token.
     */
    public TransactionPage list(int pageSize, String pageToken, TransactionFilter filter) {
        if (pageSize < 1) {
            throw new InvalidTransactionRequestException("Page size must be at least 1.");
        }
        int size = Math.min(pageSize, MAX_PAGE_SIZE);
        TransactionCursor after = pageToken == null ? null : TransactionCursor.decode(pageToken);
        try {
            return readOnlyTx.execute(status -> {
                List<Transaction> rows = repository.findPage(TransactionSpecifications.matching(filter), after,
                        size + 1);
                boolean more = rows.size() > size;
                List<Transaction> page = more ? rows.subList(0, size) : rows;
                String next = null;
                if (more) {
                    Transaction last = page.get(page.size() - 1);
                    next = TransactionCursor.after(last).encode();
                }
                if (!page.isEmpty()) {
                    repository.fetchItems(page);
                }
                return new TransactionPage(page.stream().map(TransactionResponse::of).toList(), next);
            });
        } catch (DataAccessException e) {
            throw new TransactionStorageException("Listing transactions failed", LOAD_FAILED, e);
        }
    }

    /**
     * What was spent in the matching transactions in {@code defaultCurrency}. Other currencies are only counted:
     * amounts in different currencies are never added together.
     */
    public TransactionSummary summary(TransactionFilter filter, String defaultCurrency) {
        try {
            List<TransactionQueries.CurrencyTotal> totals = readOnlyTx.execute(
                    status -> repository.totalsByCurrency(TransactionSpecifications.matching(filter)));
            BigDecimal amount = BigDecimal.ZERO;
            long count = 0;
            List<TransactionSummary.CurrencyCount> others = new ArrayList<>();
            for (TransactionQueries.CurrencyTotal total : totals) {
                if (total.currency().equals(defaultCurrency)) {
                    amount = total.amount();
                    count = total.count();
                } else {
                    others.add(new TransactionSummary.CurrencyCount(total.currency(), total.count()));
                }
            }
            return new TransactionSummary(filter.dates().from(), filter.dates().to(), defaultCurrency,
                    TransactionResponse.money(amount), count, others);
        } catch (DataAccessException e) {
            throw new TransactionStorageException("Summing transactions failed", LOAD_FAILED, e);
        }
    }

    /**
     * FIN-30: what was spent per week (Saturday to Friday) and per day in the matching transactions, in
     * {@code defaultCurrency}; other currencies are only counted.
     */
    public TransactionGroupTotals groupTotals(TransactionFilter filter, String defaultCurrency) {
        try {
            List<TransactionQueries.DayCurrencyTotal> rows = readOnlyTx.execute(
                    status -> repository.totalsByDay(TransactionSpecifications.matching(filter)));
            return WeekGrouping.group(rows, filter.dates(), defaultCurrency);
        } catch (DataAccessException e) {
            throw new TransactionStorageException("Summing transactions per day failed", LOAD_FAILED, e);
        }
    }

    /** One transaction with its category (even an archived one) and items. */
    public TransactionResponse get(UUID id) {
        try {
            return readOnlyTx.execute(status -> repository.findWithDetails(id)
                    .map(TransactionResponse::of)
                    .orElseThrow(TransactionNotFoundException::new));
        } catch (DataAccessException e) {
            throw new TransactionStorageException("Loading a transaction failed", LOAD_FAILED, e);
        }
    }

    /**
     * Replaces the transaction as a whole, items included, if {@code ifMatch} names its current version. The row is
     * locked while it is checked and written, so of two edits from the same version only the first is saved.
     */
    public TransactionResponse update(UUID id, String ifMatch, CreateTransactionRequest request) {
        if (ifMatch == null || ifMatch.isBlank()) {
            throw new VersionRequiredException();
        }
        NewTransaction input = validator.validate(request);
        try {
            try {
                return updateLocked(id, ifMatch, input);
            } catch (DataIntegrityViolationException e) {
                // Lost a race with another save linking the same receipt.
                throw alreadyLogged(input.receiptId(), e);
            }
        } catch (DataAccessException e) {
            throw new TransactionStorageException("Updating a transaction failed", SAVE_FAILED, e);
        }
    }

    /** Locks, checks the version and the references, and writes, in one database transaction. */
    private TransactionResponse updateLocked(UUID id, String ifMatch, NewTransaction input) {
        return tx.execute(status -> {
            Transaction transaction = repository.findForUpdate(id).orElseThrow(TransactionNotFoundException::new);
            if (!TransactionVersion.matches(ifMatch, transaction.getUpdatedAt())) {
                throw new TransactionChangedException();
            }
            References refs = checkUpdateReferences(transaction, input);
            Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
            if (!now.isAfter(transaction.getUpdatedAt())) {
                // Two saves within one microsecond (or a clock step back) must still give a new version.
                now = transaction.getUpdatedAt().plus(1, ChronoUnit.MICROS);
            }
            transaction.update(input.occurredOn(), input.occurredTime(), input.merchant(), input.totalAmount(),
                    input.currency(), refs.category(), input.note(), refs.receipt(), now);
            transaction.clearItems();
            repository.flush();
            for (NewItem item : input.items()) {
                transaction.addItem(UUID.randomUUID(), item.name(), item.quantity(), item.unitPrice());
            }
            repository.flush();
            return TransactionResponse.of(transaction);
        });
    }

    /** Deletes the transaction and its items. A linked receipt stays, and is no longer logged. */
    public void delete(UUID id) {
        try {
            tx.executeWithoutResult(status -> {
                Transaction transaction = repository.findForUpdate(id).orElseThrow(TransactionNotFoundException::new);
                repository.delete(transaction);
                repository.flush();
            });
        } catch (DataAccessException e) {
            throw new TransactionStorageException("Deleting a transaction failed", DELETE_FAILED, e);
        }
    }

    private record References(Category category, Receipt receipt) {
    }

    /**
     * On edit the category may be the transaction's current one even if it was archived since, or any active one.
     * The receipt may stay, be unlinked, or be swapped for another one that exists and isn't logged yet.
     */
    private References checkUpdateReferences(Transaction transaction, NewTransaction input) {
        Map<String, String> errors = new LinkedHashMap<>();
        UUID currentCategory = transaction.getCategory().getId();
        Category category = categories.findById(input.categoryId())
                .filter(c -> !c.isArchived() || c.getId().equals(currentCategory))
                .orElse(null);
        if (category == null) {
            errors.put("categoryId", "Choose a category.");
        }
        UUID receiptId = input.receiptId();
        boolean linking = receiptId != null && !receiptId.equals(transaction.getReceiptId());
        if (linking) {
            if (!receipts.existsById(receiptId)) {
                errors.put("receiptId", "This receipt no longer exists.");
            } else if (errors.isEmpty()) {
                repository.findIdByReceiptId(receiptId).ifPresent(existing -> {
                    throw new ReceiptAlreadyLoggedException(existing);
                });
            }
        }
        if (!errors.isEmpty()) {
            throw new TransactionValidationException(errors);
        }
        Receipt receipt = receiptId == null ? null
                : linking ? receipts.getReferenceById(receiptId) : transaction.getReceipt();
        return new References(category, receipt);
    }

    /** The checks that need the database: an active category, and a receipt that exists and isn't logged yet. */
    private Category checkReferences(NewTransaction input) {
        Map<String, String> errors = new LinkedHashMap<>();
        Category category = categories.findById(input.categoryId()).filter(c -> !c.isArchived()).orElse(null);
        if (category == null) {
            errors.put("categoryId", "Choose a category.");
        }
        if (input.receiptId() != null) {
            if (!receipts.existsById(input.receiptId())) {
                errors.put("receiptId", "This receipt no longer exists.");
            } else if (errors.isEmpty()) {
                repository.findIdByReceiptId(input.receiptId()).ifPresent(existing -> {
                    throw new ReceiptAlreadyLoggedException(existing);
                });
            }
        }
        if (!errors.isEmpty()) {
            throw new TransactionValidationException(errors);
        }
        return category;
    }

    /**
     * The save broke a constraint. When the receipt now has a transaction, another save won the race: a 409 naming
     * it. Anything else (such as the receipt deleted at the same moment) is a storage failure.
     */
    private ReceiptAlreadyLoggedException alreadyLogged(UUID receiptId, DataIntegrityViolationException cause) {
        if (receiptId == null) {
            throw cause;
        }
        return repository.findIdByReceiptId(receiptId)
                .map(ReceiptAlreadyLoggedException::new)
                .orElseThrow(() -> cause);
    }
}
