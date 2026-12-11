package com.finance.backend.transactions;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;

/** One page of transactions, newest first. {@code nextPageToken} is absent on the last page. */
public record TransactionPage(List<TransactionResponse> items,
        @JsonInclude(JsonInclude.Include.NON_NULL) String nextPageToken) {
}
