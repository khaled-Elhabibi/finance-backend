package com.finance.backend.receipts;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;

@RestControllerAdvice(assignableTypes = ReceiptController.class)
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

    @ExceptionHandler(ReceiptStorageException.class)
    ResponseEntity<ErrorResponse> storageFailed(ReceiptStorageException e) {
        log.error("Saving receipt failed", e);
        return ResponseEntity.status(HttpStatus.BAD_GATEWAY).body(new ErrorResponse("Could not save the receipt."));
    }
}
