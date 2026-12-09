package com.finance.backend.receipts;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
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

    @Test
    void listReturnsPageWithoutNullToken() throws Exception {
        given(service.list(20, null)).willReturn(new ReceiptPage(List.of(new ReceiptResponse(
                ID, "receipt_0912.jpg", "image/jpeg", 1, Instant.parse("2026-12-09T10:15:30Z"))), null));

        mockMvc.perform(get("/api/receipts"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].id").value(ID.toString()))
                .andExpect(jsonPath("$.items[0].fileName").value("receipt_0912.jpg"))
                .andExpect(jsonPath("$.nextPageToken").doesNotExist());
    }

    @Test
    void listPassesPageSizeAndToken() throws Exception {
        given(service.list(5, "abc")).willReturn(new ReceiptPage(List.of(), "next"));

        mockMvc.perform(get("/api/receipts").param("pageSize", "5").param("pageToken", "abc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nextPageToken").value("next"));
    }

    @Test
    void listInvalidReturns400() throws Exception {
        given(service.list(20, "bad")).willThrow(new InvalidReceiptException("Invalid page token."));

        mockMvc.perform(get("/api/receipts").param("pageToken", "bad"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invalid page token."));
    }

    @Test
    void listStorageFailureReturns502WithLoadMessage() throws Exception {
        given(service.list(20, null)).willThrow(
                new ReceiptStorageException("db down", "Could not load receipts.", new RuntimeException()));

        mockMvc.perform(get("/api/receipts"))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.message").value("Could not load receipts."));
    }

    @Test
    void imageReturnsBytesWithTypeAndCaching() throws Exception {
        given(service.image(ID)).willReturn(new ReceiptImage("image/png", new byte[] {7, 8, 9}));

        mockMvc.perform(get("/api/receipts/" + ID + "/image"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "image/png"))
                .andExpect(header().string("Cache-Control", "max-age=86400, private"))
                .andExpect(content().bytes(new byte[] {7, 8, 9}));
    }

    @Test
    void imageNotFoundReturns404() throws Exception {
        given(service.image(ID)).willThrow(new ReceiptNotFoundException());

        mockMvc.perform(get("/api/receipts/" + ID + "/image"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Receipt not found."));
    }

    @Test
    void imageMalformedIdReturns404() throws Exception {
        mockMvc.perform(get("/api/receipts/not-a-uuid/image"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Receipt not found."));
    }
}
