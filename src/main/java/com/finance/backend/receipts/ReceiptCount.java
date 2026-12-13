package com.finance.backend.receipts;

/** How many receipts match a filter, e.g. those not logged yet (the Receipts tab badge). */
public record ReceiptCount(long count) {
}
