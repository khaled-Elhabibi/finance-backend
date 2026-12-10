package com.finance.backend.receipts;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;

/** One page of receipts, newest first. {@code nextPageToken} is absent on the last page. */
public record ReceiptPage(List<ReceiptResponse> items, @JsonInclude(JsonInclude.Include.NON_NULL) String nextPageToken) {
}
