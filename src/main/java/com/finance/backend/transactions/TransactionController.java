package com.finance.backend.transactions;

import java.net.URI;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/transactions")
public class TransactionController {

    private final TransactionService service;
    private final TransactionOptions options;

    public TransactionController(TransactionService service,
            @Value("${app.transactions.default-currency}") String defaultCurrency) {
        if (!TransactionValidator.isIsoCurrency(defaultCurrency)) {
            throw new IllegalStateException("app.transactions.default-currency is not an ISO 4217 code: "
                    + defaultCurrency);
        }
        this.service = service;
        this.options = new TransactionOptions(defaultCurrency);
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<TransactionResponse> create(@RequestBody CreateTransactionRequest request) {
        TransactionResponse saved = service.create(request);
        return ResponseEntity.created(URI.create("/api/transactions/" + saved.id()))
                .eTag(TransactionVersion.of(saved.updatedAt()))
                .body(saved);
    }

    /** Newest first; {@code from} / {@code to} (optional, inclusive) keep only transactions dated in between. */
    @GetMapping
    public TransactionPage list(@RequestParam(defaultValue = "20") int pageSize,
            @RequestParam(required = false) String pageToken, @RequestParam(required = false) String from,
            @RequestParam(required = false) String to) {
        return service.list(pageSize, pageToken, DateRange.parse(from, to));
    }

    /**
     * The total spent between {@code from} and {@code to} (both optional, inclusive, {@code YYYY-MM-DD}) in the
     * default currency, with the other currencies counted. {@code 400} for a bad date or a reversed range.
     */
    @GetMapping("/summary")
    public TransactionSummary summary(@RequestParam(required = false) String from,
            @RequestParam(required = false) String to) {
        return service.summary(DateRange.parse(from, to), options.defaultCurrency());
    }

    /**
     * FIN-30: totals per week (Saturday to Friday) with the days inside, newest first, between {@code from} and
     * {@code to} (both optional, inclusive). Same range rules and {@code 400}s as the list.
     */
    @GetMapping("/totals")
    public TransactionGroupTotals totals(@RequestParam(required = false) String from,
            @RequestParam(required = false) String to) {
        return service.groupTotals(DateRange.parse(from, to), options.defaultCurrency());
    }

    /** Defaults for the Add transaction form. Categories come from {@code GET /api/categories}. */
    @GetMapping("/options")
    public TransactionOptions options() {
        return options;
    }

    /** With an {@code ETag}: send it back in {@code If-Match} when saving an edit. */
    @GetMapping("/{id}")
    public ResponseEntity<TransactionResponse> get(@PathVariable String id) {
        TransactionResponse transaction = service.get(parseId(id));
        return ResponseEntity.ok().eTag(TransactionVersion.of(transaction.updatedAt())).body(transaction);
    }

    /** Replaces the transaction as a whole. {@code If-Match} is required: {@code 428} without it, {@code 412} if stale. */
    @PutMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<TransactionResponse> update(@PathVariable String id,
            @RequestHeader(name = "If-Match", required = false) String ifMatch,
            @RequestBody CreateTransactionRequest request) {
        TransactionResponse saved = service.update(parseId(id), ifMatch, request);
        return ResponseEntity.ok().eTag(TransactionVersion.of(saved.updatedAt())).body(saved);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable String id) {
        service.delete(parseId(id));
        return ResponseEntity.noContent().build();
    }

    private static UUID parseId(String id) {
        try {
            return UUID.fromString(id);
        } catch (IllegalArgumentException e) {
            throw new TransactionNotFoundException();
        }
    }
}
