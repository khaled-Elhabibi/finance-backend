package com.finance.backend.transactions;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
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
        Transaction transaction = new Transaction(UUID.randomUUID(), input.occurredOn(), input.merchant(),
                input.totalAmount(), input.currency(), category, input.note(), receipt, SOURCE_MANUAL, now, now);
        for (NewItem item : input.items()) {
            transaction.addItem(UUID.randomUUID(), item.name(), item.quantity(), item.unitPrice());
        }
        return transaction;
    }

    /** Two queries per page whatever its size: the transactions with their categories, then all their items. */
    public TransactionPage list(int pageSize, String pageToken) {
        if (pageSize < 1) {
            throw new InvalidTransactionRequestException("Page size must be at least 1.");
        }
        int size = Math.min(pageSize, MAX_PAGE_SIZE);
        TransactionCursor after = pageToken == null ? null : TransactionCursor.decode(pageToken);
        try {
            return readOnlyTx.execute(status -> {
                List<Transaction> rows = repository.findPage(after, size + 1);
                boolean more = rows.size() > size;
                List<Transaction> page = more ? rows.subList(0, size) : rows;
                String next = null;
                if (more) {
                    Transaction last = page.get(page.size() - 1);
                    next = new TransactionCursor(last.getOccurredOn(), last.getCreatedAt(), last.getId()).encode();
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
