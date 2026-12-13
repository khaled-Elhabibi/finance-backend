package com.finance.backend.transactions;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

/** A request that passed {@link TransactionValidator}: trimmed, parsed and in range. */
record NewTransaction(LocalDate occurredOn, LocalTime occurredTime, String merchant, BigDecimal totalAmount, String currency, UUID categoryId,
        String note, UUID receiptId, List<NewItem> items) {

    record NewItem(String name, BigDecimal quantity, BigDecimal unitPrice) {
    }
}
