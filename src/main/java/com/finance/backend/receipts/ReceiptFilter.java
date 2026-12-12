package com.finance.backend.receipts;

/** Which receipts a list shows: all of them, only those logged as a transaction, or only those not logged yet. */
public enum ReceiptFilter {
    ALL, LINKED, UNLINKED;

    /** {@code null} (no filter asked for) lists all receipts. */
    public static ReceiptFilter of(Boolean linked) {
        if (linked == null) {
            return ALL;
        }
        return linked ? LINKED : UNLINKED;
    }
}
