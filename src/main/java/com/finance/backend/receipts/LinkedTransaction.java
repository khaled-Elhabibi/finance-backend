package com.finance.backend.receipts;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * The transaction a receipt was logged as, enough for "Logged · 5.00 EGP". Read with the receipt in one query
 * (a join), so the receipts package doesn't depend on the transactions one.
 */
public record LinkedTransaction(UUID id, BigDecimal totalAmount, String currency) {
}
