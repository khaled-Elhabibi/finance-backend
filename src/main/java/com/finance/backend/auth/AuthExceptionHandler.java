package com.finance.backend.auth;

import java.util.Map;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import com.finance.backend.receipts.ErrorResponse;

@RestControllerAdvice(assignableTypes = AuthController.class)
public class AuthExceptionHandler {

    /** A form error: one message for the form, and one per wrong field. */
    public record FieldErrorResponse(String message, Map<String, String> fieldErrors) {
    }

    @ExceptionHandler(InvalidSignupException.class)
    ResponseEntity<FieldErrorResponse> invalid(InvalidSignupException e) {
        return ResponseEntity.badRequest().body(new FieldErrorResponse(e.getMessage(), e.fieldErrors()));
    }

    @ExceptionHandler(EmailTakenException.class)
    ResponseEntity<FieldErrorResponse> emailTaken(EmailTakenException e) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(new FieldErrorResponse(e.getMessage(), Map.of("email", e.getMessage())));
    }

    @ExceptionHandler(SignupClosedException.class)
    ResponseEntity<ErrorResponse> closed(SignupClosedException e) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(new ErrorResponse(e.getMessage()));
    }

    @ExceptionHandler(TooManySignupsException.class)
    ResponseEntity<ErrorResponse> tooMany(TooManySignupsException e) {
        long seconds = Math.max(1, (e.retryAfter().toMillis() + 999) / 1000);
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .header(HttpHeaders.RETRY_AFTER, Long.toString(seconds))
                .body(new ErrorResponse(e.getMessage()));
    }

    @ExceptionHandler(NotSignedInException.class)
    ResponseEntity<ErrorResponse> notSignedIn(NotSignedInException e) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(new ErrorResponse(e.getMessage()));
    }
}
