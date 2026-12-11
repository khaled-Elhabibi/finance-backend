package com.finance.backend.web;

import java.util.Map;

/** A 400 for a form: one overall message and a message per field (keys like {@code items[0].name}). */
public record ValidationErrorResponse(String message, Map<String, String> fieldErrors) {
}
