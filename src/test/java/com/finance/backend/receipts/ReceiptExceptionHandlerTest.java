package com.finance.backend.receipts;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

class ReceiptExceptionHandlerTest {

    @Test
    void uploadOverServerLimitReturns400WithSizeMessage() {
        var response = new ReceiptExceptionHandler().tooLarge(new MaxUploadSizeExceededException(11L * 1024 * 1024));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody()).isEqualTo(new ErrorResponse("File is larger than 10 MB."));
    }
}
