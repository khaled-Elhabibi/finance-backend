package com.finance.backend.transactions;

import java.time.Instant;

/**
 * The entity tag of a transaction: its {@code updated_at}, which every save changes. Sent as {@code ETag} and
 * expected back in {@code If-Match}, so an edit made from an old copy is refused instead of overwriting.
 */
final class TransactionVersion {

    private TransactionVersion() {
    }

    static String of(Instant updatedAt) {
        return "\"" + updatedAt + "\"";
    }

    /** True if the {@code If-Match} value names this version; {@code *} matches any. Weak tags never match. */
    static boolean matches(String ifMatch, Instant updatedAt) {
        String current = of(updatedAt);
        for (String tag : ifMatch.split(",")) {
            String t = tag.strip();
            if (t.equals("*") || t.equals(current)) {
                return true;
            }
        }
        return false;
    }
}
