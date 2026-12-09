package com.finance.backend.receipts;

import java.net.URI;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/receipts")
public class ReceiptController {

    private final ReceiptService service;

    public ReceiptController(ReceiptService service) {
        this.service = service;
    }

    @PostMapping(consumes = "multipart/form-data")
    public ResponseEntity<ReceiptResponse> upload(@RequestParam("file") MultipartFile file) {
        ReceiptResponse receipt = service.upload(file);
        return ResponseEntity.created(URI.create("/api/receipts/" + receipt.id())).body(receipt);
    }
}
