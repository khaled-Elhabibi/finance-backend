package com.finance.backend.transactions;

import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.finance.backend.receipts.ErrorResponse;
import com.finance.backend.web.ValidationErrorResponse;

@RestControllerAdvice(basePackageClasses = TransactionController.class)
public class TransactionExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(TransactionExceptionHandler.class);

    /** The 409 body: which transaction the receipt already has, so the form can link to it. */
    public record AlreadyLoggedResponse(String message,
            @JsonInclude(JsonInclude.Include.NON_NULL) UUID transactionId) {
    }

    @ExceptionHandler(TransactionValidationException.class)
    ResponseEntity<ValidationErrorResponse> invalid(TransactionValidationException e) {
        return ResponseEntity.badRequest().body(new ValidationErrorResponse(e.getMessage(), e.fieldErrors()));
    }

    @ExceptionHandler(InvalidTransactionRequestException.class)
    ResponseEntity<ValidationErrorResponse> badRequest(InvalidTransactionRequestException e) {
        return ResponseEntity.badRequest().body(new ValidationErrorResponse(e.getMessage(), Map.of()));
    }

    @ExceptionHandler(ReceiptAlreadyLoggedException.class)
    ResponseEntity<AlreadyLoggedResponse> alreadyLogged(ReceiptAlreadyLoggedException e) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(new AlreadyLoggedResponse(e.getMessage(), e.transactionId()));
    }

    @ExceptionHandler(TransactionNotFoundException.class)
    ResponseEntity<ErrorResponse> notFound(TransactionNotFoundException e) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(new ErrorResponse(e.getMessage()));
    }

    @ExceptionHandler(TransactionChangedException.class)
    ResponseEntity<ErrorResponse> changed(TransactionChangedException e) {
        return ResponseEntity.status(HttpStatus.PRECONDITION_FAILED).body(new ErrorResponse(e.getMessage()));
    }

    @ExceptionHandler(VersionRequiredException.class)
    ResponseEntity<ErrorResponse> versionRequired(VersionRequiredException e) {
        return ResponseEntity.status(HttpStatus.PRECONDITION_REQUIRED).body(new ErrorResponse(e.getMessage()));
    }

    @ExceptionHandler(TransactionStorageException.class)
    ResponseEntity<ErrorResponse> storageFailed(TransactionStorageException e) {
        log.error("Transaction storage failed", e);
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(new ErrorResponse(e.userMessage()));
    }
}
