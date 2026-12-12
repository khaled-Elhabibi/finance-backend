package com.finance.backend.transactions;

import java.util.List;

/**
 * The JSON body of {@code POST /api/transactions} and {@code PUT /api/transactions/{id}}. Everything is a string so
 * it is validated exactly as sent: money is never parsed as a floating point number, and every problem gets its own
 * message.
 */
public record CreateTransactionRequest(String occurredOn, String merchant, String totalAmount, String currency,
        String categoryId, String note, String receiptId, List<Item> items) {

    public record Item(String name, String quantity, String unitPrice) {
    }
}
