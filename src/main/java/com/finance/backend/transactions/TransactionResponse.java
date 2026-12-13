package com.finance.backend.transactions;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.finance.backend.categories.CategoryResponse;

/**
 * {@code occurredTime} is {@code "HH:mm"}, left out when unknown. Money is sent as strings ({@code "5.00"}) so no
 * client ever reads it as a floating point number.
 */
public record TransactionResponse(UUID id, LocalDate occurredOn,
        @JsonFormat(pattern = "HH:mm") @JsonInclude(JsonInclude.Include.NON_NULL) LocalTime occurredTime,
        String merchant, String totalAmount, String currency,
        CategoryResponse category, @JsonInclude(JsonInclude.Include.NON_NULL) String note,
        @JsonInclude(JsonInclude.Include.NON_NULL) UUID receiptId, String source, List<Item> items,
        Instant createdAt, Instant updatedAt) {

    public record Item(String name, String quantity, String unitPrice) {
    }

    /** Reads the category and items: call while they are loaded (see {@link TransactionService#list}). */
    static TransactionResponse of(Transaction t) {
        return new TransactionResponse(t.getId(), t.getOccurredOn(), t.getOccurredTime(), t.getMerchant(), money(t.getTotalAmount()),
                t.getCurrency(), CategoryResponse.of(t.getCategory()), t.getNote(), t.getReceiptId(), t.getSource(),
                t.getItems().stream()
                        .map(i -> new Item(i.getName(), quantity(i.getQuantity()), money(i.getUnitPrice())))
                        .toList(),
                t.getCreatedAt(), t.getUpdatedAt());
    }

    static String money(BigDecimal amount) {
        return amount.setScale(2).toPlainString();
    }

    /** {@code 1.000} → {@code "1"}, {@code 0.250} → {@code "0.25"}. */
    static String quantity(BigDecimal quantity) {
        return quantity.stripTrailingZeros().toPlainString();
    }
}
