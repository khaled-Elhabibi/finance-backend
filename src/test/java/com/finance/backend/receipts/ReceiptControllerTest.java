package com.finance.backend.receipts;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(ReceiptController.class)
class ReceiptControllerTest {

    private static final UUID ID = UUID.fromString("3f2b1c9e-0d4a-4b7e-9a51-2c6f8e1d7a10");

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ReceiptService service;

    private final MockMultipartFile jpg = new MockMultipartFile("file", "receipt_0912.jpg", "image/jpeg", new byte[] {1});

    @Test
    void uploadReturns201WithReceipt() throws Exception {
        given(service.upload(any())).willReturn(new ReceiptResponse(
                ID, "receipt_0912.jpg", "image/jpeg", 1, Instant.parse("2026-12-09T10:15:30Z")));

        mockMvc.perform(multipart("/api/receipts").file(jpg))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/receipts/" + ID))
                .andExpect(jsonPath("$.id").value(ID.toString()))
                .andExpect(jsonPath("$.fileName").value("receipt_0912.jpg"))
                .andExpect(jsonPath("$.contentType").value("image/jpeg"))
                .andExpect(jsonPath("$.size").value(1))
                .andExpect(jsonPath("$.uploadedAt").value("2026-12-09T10:15:30Z"));
    }

    @Test
    void invalidReceiptReturns400WithMessage() throws Exception {
        given(service.upload(any())).willThrow(new InvalidReceiptException("File is larger than 10 MB."));

        mockMvc.perform(multipart("/api/receipts").file(jpg))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("File is larger than 10 MB."));
    }

    @Test
    void storageFailureReturns502() throws Exception {
        given(service.upload(any())).willThrow(new ReceiptStorageException("boom", new RuntimeException()));

        mockMvc.perform(multipart("/api/receipts").file(jpg))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.message").value("Could not save the receipt."));
    }

    @Test
    void missingFilePartReturns400() throws Exception {
        mockMvc.perform(multipart("/api/receipts"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("No file was sent."));
    }
}
