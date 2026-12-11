package com.finance.backend.transactions;

import java.net.URI;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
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
        return ResponseEntity.created(URI.create("/api/transactions/" + saved.id())).body(saved);
    }

    @GetMapping
    public TransactionPage list(@RequestParam(defaultValue = "20") int pageSize,
            @RequestParam(required = false) String pageToken) {
        return service.list(pageSize, pageToken);
    }

    /** Defaults for the Add transaction form. Categories come from {@code GET /api/categories}. */
    @GetMapping("/options")
    public TransactionOptions options() {
        return options;
    }
}
