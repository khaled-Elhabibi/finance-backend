package com.finance.backend.receipts;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;

/**
 * Not limited to ReceiptController: multipart errors are thrown while the request body is parsed,
 * before Spring knows which controller handles it, so a controller-scoped advice would never see them.
 */
@RestControllerAdvice
public class ReceiptExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ReceiptExceptionHandler.class);

    @ExceptionHandler(InvalidReceiptException.class)
    ResponseEntity<ErrorResponse> invalid(InvalidReceiptException e) {
        return ResponseEntity.badRequest().body(new ErrorResponse(e.getMessage()));
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    ResponseEntity<ErrorResponse> tooLarge(MaxUploadSizeExceededException e) {
        return ResponseEntity.badRequest().body(new ErrorResponse("File is larger than 10 MB."));
    }

    @ExceptionHandler({MissingServletRequestPartException.class, MultipartException.class})
    ResponseEntity<ErrorResponse> noFile(Exception e) {
        return ResponseEntity.badRequest().body(new ErrorResponse("No file was sent."));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<ErrorResponse> unreadable(HttpMessageNotReadableException e) {
        return ResponseEntity.badRequest().body(new ErrorResponse("Invalid request body."));
    }

    @ExceptionHandler(ReceiptStorageException.class)
    ResponseEntity<ErrorResponse> storageFailed(ReceiptStorageException e) {
        log.error("Receipt storage failed", e);
        return ResponseEntity.status(HttpStatus.BAD_GATEWAY).body(new ErrorResponse(e.userMessage()));
    }

    @ExceptionHandler(ReceiptNotFoundException.class)
    ResponseEntity<ErrorResponse> notFound(ReceiptNotFoundException e) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(new ErrorResponse(e.getMessage()));
    }
}
