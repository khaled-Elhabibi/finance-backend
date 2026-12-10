package com.finance.backend.receipts;

public class ReceiptNotFoundException extends RuntimeException {

    public ReceiptNotFoundException() {
        super("Receipt not found.");
    }
}
