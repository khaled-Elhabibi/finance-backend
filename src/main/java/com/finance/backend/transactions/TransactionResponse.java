package com.finance.backend.transactions;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.finance.backend.categories.Category;
import com.finance.backend.categories.CategoryResponse;

/** Money is sent as strings ({@code "5.00"}) so no client ever reads it as a floating point number. */
public record TransactionResponse(UUID id, LocalDate occurredOn, String merchant, String totalAmount, String currency,
        CategoryResponse category, @JsonInclude(JsonInclude.Include.NON_NULL) String note,
        @JsonInclude(JsonInclude.Include.NON_NULL) UUID receiptId, String source, List<Item> items,
        Instant createdAt) {

    public record Item(String name, String quantity, String unitPrice) {
    }

    static TransactionResponse of(Transaction t, Category category, List<TransactionItem> items) {
        return new TransactionResponse(t.id(), t.occurredOn(), t.merchant(), money(t.totalAmount()), t.currency(),
                CategoryResponse.of(category), t.note(), t.receiptId(), t.source(),
                items.stream().map(i -> new Item(i.name(), quantity(i.quantity()), money(i.unitPrice()))).toList(),
                t.createdAt());
    }

    static String money(BigDecimal amount) {
        return amount.setScale(2).toPlainString();
    }

    /** {@code 1.000} → {@code "1"}, {@code 0.250} → {@code "0.25"}. */
    static String quantity(BigDecimal quantity) {
        return quantity.stripTrailingZeros().toPlainString();
    }
}
