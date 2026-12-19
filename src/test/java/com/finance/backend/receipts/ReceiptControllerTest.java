package com.finance.backend.receipts;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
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
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import com.finance.backend.auth.SignedIn;

@SignedIn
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
        given(service.list(20, null, ReceiptFilter.ALL)).willReturn(new ReceiptPage(List.of(new ReceiptResponse(
                ID, "receipt_0912.jpg", "image/jpeg", 1, Instant.parse("2026-12-09T10:15:30Z"))), null));

        mockMvc.perform(get("/api/receipts"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].id").value(ID.toString()))
                .andExpect(jsonPath("$.items[0].fileName").value("receipt_0912.jpg"))
                .andExpect(jsonPath("$.nextPageToken").doesNotExist());
    }

    @Test
    void listPassesPageSizeAndToken() throws Exception {
        given(service.list(5, "abc", ReceiptFilter.ALL)).willReturn(new ReceiptPage(List.of(), "next"));

        mockMvc.perform(get("/api/receipts").param("pageSize", "5").param("pageToken", "abc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nextPageToken").value("next"));
    }

    @Test
    void listInvalidReturns400() throws Exception {
        given(service.list(20, "bad", ReceiptFilter.ALL)).willThrow(new InvalidReceiptException("Invalid page token."));

        mockMvc.perform(get("/api/receipts").param("pageToken", "bad"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invalid page token."));
    }

    @Test
    void listStorageFailureReturns502WithLoadMessage() throws Exception {
        given(service.list(20, null, ReceiptFilter.ALL)).willThrow(
                new ReceiptStorageException("db down", "Could not load receipts.", new RuntimeException()));

        mockMvc.perform(get("/api/receipts"))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.message").value("Could not load receipts."));
    }

    @Test
    void listPassesLinkedFilter() throws Exception {
        given(service.list(20, null, ReceiptFilter.UNLINKED)).willReturn(new ReceiptPage(List.of(), null));

        mockMvc.perform(get("/api/receipts").param("linked", "false")).andExpect(status().isOk());

        verify(service).list(20, null, ReceiptFilter.UNLINKED);
    }

    @Test
    void listWithoutLinkedListsAll() throws Exception {
        given(service.list(20, null, ReceiptFilter.ALL)).willReturn(new ReceiptPage(List.of(), null));

        mockMvc.perform(get("/api/receipts")).andExpect(status().isOk());

        verify(service).list(20, null, ReceiptFilter.ALL);
    }

    @Test
    void listRejectsABadLinkedValue() throws Exception {
        mockMvc.perform(get("/api/receipts").param("linked", "maybe")).andExpect(status().isBadRequest());
    }

    @Test
    void countReturnsUnlinkedCount() throws Exception {
        given(service.count(ReceiptFilter.UNLINKED)).willReturn(new ReceiptCount(3));

        mockMvc.perform(get("/api/receipts/count").param("linked", "false"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.count").value(3));
    }

    @Test
    void countIsNotMistakenForAReceiptId() throws Exception {
        given(service.count(ReceiptFilter.UNLINKED)).willReturn(new ReceiptCount(0));

        mockMvc.perform(get("/api/receipts/count").param("linked", "false")).andExpect(status().isOk());

        verify(service, never()).get(any());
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

    // ---- FIN-17

    private static final Instant UPLOADED = Instant.parse("2026-12-09T14:32:00Z");
    private static final Instant CHANGED = Instant.parse("2026-12-10T08:00:00Z");

    @Test
    void getReturnsReceipt() throws Exception {
        given(service.get(ID)).willReturn(new ReceiptResponse(ID, "Lunch", "receipt_0912.jpg", "image/jpeg", 3,
                UPLOADED, CHANGED, null));

        mockMvc.perform(get("/api/receipts/" + ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(ID.toString()))
                .andExpect(jsonPath("$.name").value("Lunch"))
                .andExpect(jsonPath("$.fileName").value("receipt_0912.jpg"))
                .andExpect(jsonPath("$.uploadedAt").value("2026-12-09T14:32:00Z"))
                .andExpect(jsonPath("$.updatedAt").value("2026-12-10T08:00:00Z"))
                .andExpect(jsonPath("$.imageReplacedAt").doesNotExist());
    }

    @Test
    void getNotFoundReturns404() throws Exception {
        given(service.get(ID)).willThrow(new ReceiptNotFoundException());

        mockMvc.perform(get("/api/receipts/" + ID))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Receipt not found."));
    }

    @Test
    void getMalformedIdReturns404() throws Exception {
        mockMvc.perform(get("/api/receipts/nope")).andExpect(status().isNotFound());
    }

    @Test
    void patchRenamesReceipt() throws Exception {
        given(service.rename(ID, "Lunch")).willReturn(new ReceiptResponse(ID, "Lunch", "a.jpg", "image/jpeg", 3,
                UPLOADED, CHANGED, null));

        mockMvc.perform(patch("/api/receipts/" + ID).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Lunch\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Lunch"));
    }

    @Test
    void patchInvalidNameReturns400() throws Exception {
        given(service.rename(ID, "")).willThrow(new InvalidReceiptException("Enter a name for this receipt."));

        mockMvc.perform(patch("/api/receipts/" + ID).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Enter a name for this receipt."));
    }

    @Test
    void patchWithoutBodyReturns400() throws Exception {
        mockMvc.perform(patch("/api/receipts/" + ID).contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invalid request body."));
    }

    @Test
    void putImageReplacesPhoto() throws Exception {
        given(service.replaceImage(eq(ID), any())).willReturn(new ReceiptResponse(ID, "Lunch", "IMG_4822.png",
                "image/png", 1, UPLOADED, CHANGED, CHANGED));

        mockMvc.perform(multipart(HttpMethod.PUT, "/api/receipts/" + ID + "/image").file(jpg))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fileName").value("IMG_4822.png"))
                .andExpect(jsonPath("$.imageReplacedAt").value("2026-12-10T08:00:00Z"));
    }

    @Test
    void putImageWithoutFileReturns400() throws Exception {
        mockMvc.perform(multipart(HttpMethod.PUT, "/api/receipts/" + ID + "/image"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("No file was sent."));
    }

    @Test
    void deleteReturns204() throws Exception {
        mockMvc.perform(delete("/api/receipts/" + ID)).andExpect(status().isNoContent());

        verify(service).delete(ID);
    }

    @Test
    void deleteNotFoundReturns404() throws Exception {
        willThrow(new ReceiptNotFoundException()).given(service).delete(ID);

        mockMvc.perform(delete("/api/receipts/" + ID)).andExpect(status().isNotFound());
    }

    @Test
    void deleteStorageFailureReturns502() throws Exception {
        willThrow(new ReceiptStorageException("db down", "Could not delete the receipt.", new RuntimeException()))
                .given(service).delete(ID);

        mockMvc.perform(delete("/api/receipts/" + ID))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.message").value("Could not delete the receipt."));
    }
}
