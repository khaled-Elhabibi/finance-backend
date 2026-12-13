package com.finance.backend.transactions;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Currency;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

import com.finance.backend.transactions.NewTransaction.NewItem;

/**
 * Checks a {@link CreateTransactionRequest} field by field and collects every problem, so the form can show them
 * all at once. Checks that need the database (category, receipt) are done by {@link TransactionService}.
 */
@Component
public class TransactionValidator {

    static final int MAX_MERCHANT = 100;
    static final int MAX_NOTE = 500;
    static final int MAX_ITEM_NAME = 100;
    static final int MAX_ITEMS = 100;

    /** Up to numeric(12,2): 10 digits before the point, at most 2 after. No sign, no exponent. */
    private static final Pattern MONEY = Pattern.compile("\\d{1,10}(\\.\\d{1,2})?");
    /** Up to numeric(10,3). */
    private static final Pattern QUANTITY = Pattern.compile("\\d{1,7}(\\.\\d{1,3})?");
    /** 24-hour {@code HH:mm}, as an {@code <input type="time">} sends it. */
    private static final Pattern TIME = Pattern.compile("([01]\\d|2[0-3]):[0-5]\\d");
    private static final Pattern CURRENCY = Pattern.compile("[A-Z]{3}");

    static final String AMOUNT_MESSAGE = "Enter an amount above 0 with at most 2 decimals.";

    private final Clock clock;

    public TransactionValidator(Clock clock) {
        this.clock = clock;
    }

    /** The parsed transaction, or a {@link TransactionValidationException} listing every invalid field. */
    NewTransaction validate(CreateTransactionRequest request) {
        Map<String, String> errors = new LinkedHashMap<>();

        LocalDate occurredOn = date(request.occurredOn(), errors);
        LocalTime occurredTime = time(request.occurredTime(), errors);
        String merchant = requiredText(request.merchant(), MAX_MERCHANT, "merchant", "Enter where you bought it.",
                errors);
        BigDecimal total = money(request.totalAmount(), "totalAmount", errors);
        String currency = currency(request.currency(), errors);
        UUID categoryId = uuid(request.categoryId(), "categoryId", "Choose a category.", errors);
        String note = optionalText(request.note(), MAX_NOTE, "note", errors);
        UUID receiptId = request.receiptId() == null || request.receiptId().isBlank() ? null
                : uuid(request.receiptId(), "receiptId", "This receipt no longer exists.", errors);
        List<NewItem> items = items(request.items(), errors);

        if (!errors.isEmpty()) {
            throw new TransactionValidationException(errors);
        }
        return new NewTransaction(occurredOn, occurredTime, merchant, total, currency, categoryId, note, receiptId, items);
    }

    /**
     * Not after tomorrow (UTC). The server doesn't know the user's time zone yet, so one day of slack keeps
     * "today" valid everywhere; the form applies the strict rule with the browser's own date.
     */
    private LocalDate date(String value, Map<String, String> errors) {
        if (value == null || value.isBlank()) {
            errors.put("occurredOn", "Enter the date.");
            return null;
        }
        try {
            LocalDate date = LocalDate.parse(value.strip());
            if (date.isAfter(LocalDate.now(clock).plusDays(1))) {
                errors.put("occurredOn", "Date can't be in the future.");
            }
            return date;
        } catch (DateTimeParseException e) {
            errors.put("occurredOn", "Enter a valid date.");
            return null;
        }
    }

    /**
     * Optional. No future check here: without the user's time zone the server can't tell, and the date check above
     * already bounds it; the form rejects a time later today with the browser's own clock.
     */
    private static LocalTime time(String value, Map<String, String> errors) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String trimmed = value.strip();
        if (!TIME.matcher(trimmed).matches()) {
            errors.put("occurredTime", "Enter a valid time.");
            return null;
        }
        return LocalTime.parse(trimmed);
    }

    private static BigDecimal money(String value, String field, Map<String, String> errors) {
        BigDecimal amount = decimal(value, MONEY);
        if (amount == null || amount.signum() <= 0) {
            errors.put(field, AMOUNT_MESSAGE);
            return null;
        }
        return amount.setScale(2);
    }

    private static BigDecimal quantity(String value, String field, Map<String, String> errors) {
        if (value == null || value.isBlank()) {
            return BigDecimal.ONE;
        }
        BigDecimal quantity = decimal(value, QUANTITY);
        if (quantity == null || quantity.signum() <= 0) {
            errors.put(field, "Enter a quantity above 0 with at most 3 decimals.");
            return null;
        }
        return quantity;
    }

    private static BigDecimal decimal(String value, Pattern pattern) {
        if (value == null) {
            return null;
        }
        String trimmed = value.strip();
        return pattern.matcher(trimmed).matches() ? new BigDecimal(trimmed) : null;
    }

    private static String currency(String value, Map<String, String> errors) {
        String code = value == null ? "" : value.strip().toUpperCase(Locale.ROOT);
        if (code.isEmpty()) {
            errors.put("currency", "Enter the currency.");
            return null;
        }
        if (!CURRENCY.matcher(code).matches() || !isIsoCurrency(code)) {
            errors.put("currency", "Unknown currency.");
            return null;
        }
        return code;
    }

    static boolean isIsoCurrency(String code) {
        try {
            Currency.getInstance(code);
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static UUID uuid(String value, String field, String message, Map<String, String> errors) {
        try {
            return UUID.fromString(value == null ? "" : value.strip());
        } catch (IllegalArgumentException e) {
            errors.put(field, message);
            return null;
        }
    }

    private static String requiredText(String value, int max, String field, String emptyMessage,
            Map<String, String> errors) {
        String trimmed = value == null ? "" : value.strip();
        if (trimmed.isEmpty()) {
            errors.put(field, emptyMessage);
            return null;
        }
        return withinLength(trimmed, max, field, errors);
    }

    private static String optionalText(String value, int max, String field, Map<String, String> errors) {
        String trimmed = value == null ? "" : value.strip();
        return trimmed.isEmpty() ? null : withinLength(trimmed, max, field, errors);
    }

    private static String withinLength(String text, int max, String field, Map<String, String> errors) {
        if (text.codePointCount(0, text.length()) > max) {
            errors.put(field, "Use " + max + " characters or fewer.");
            return null;
        }
        return text;
    }

    private static List<NewItem> items(List<CreateTransactionRequest.Item> items, Map<String, String> errors) {
        if (items == null || items.isEmpty()) {
            return List.of();
        }
        if (items.size() > MAX_ITEMS) {
            errors.put("items", "Use " + MAX_ITEMS + " items or fewer.");
            return List.of();
        }
        List<NewItem> result = new ArrayList<>();
        for (int i = 0; i < items.size(); i++) {
            CreateTransactionRequest.Item item = items.get(i);
            String prefix = "items[" + i + "].";
            if (item == null) {
                errors.put(prefix + "name", "Enter the item name.");
                continue;
            }
            String name = requiredText(item.name(), MAX_ITEM_NAME, prefix + "name", "Enter the item name.", errors);
            BigDecimal quantity = quantity(item.quantity(), prefix + "quantity", errors);
            BigDecimal unitPrice = money(item.unitPrice(), prefix + "unitPrice", errors);
            result.add(new NewItem(name, quantity, unitPrice));
        }
        return result;
    }
}
