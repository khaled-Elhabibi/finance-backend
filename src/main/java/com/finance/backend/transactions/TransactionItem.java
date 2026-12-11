package com.finance.backend.transactions;

import java.math.BigDecimal;
import java.util.UUID;

/** A line on a transaction; {@code position} keeps the order the user entered them in. */
public record TransactionItem(UUID id, UUID transactionId, int position, String name, BigDecimal quantity,
        BigDecimal unitPrice) {
}
