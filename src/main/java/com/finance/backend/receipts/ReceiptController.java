package com.finance.backend.receipts;

import java.net.URI;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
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

    @GetMapping("/count")
    public ReceiptCount count(@RequestParam(required = false) Boolean linked) {
        return service.count(ReceiptFilter.of(linked));
    }

    @GetMapping
    public ReceiptPage list(@RequestParam(defaultValue = "20") int pageSize,
            @RequestParam(required = false) String pageToken,
            @RequestParam(required = false) Boolean linked) {
        return service.list(pageSize, pageToken, ReceiptFilter.of(linked));
    }

    @GetMapping("/{id}")
    public ReceiptResponse get(@PathVariable String id) {
        return service.get(parseId(id));
    }

    @PatchMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ReceiptResponse rename(@PathVariable String id, @RequestBody RenameRequest request) {
        return service.rename(parseId(id), request.name());
    }

    @PutMapping(path = "/{id}/image", consumes = "multipart/form-data")
    public ReceiptResponse replaceImage(@PathVariable String id, @RequestParam("file") MultipartFile file) {
        return service.replaceImage(parseId(id), file);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable String id) {
        service.delete(parseId(id));
        return ResponseEntity.noContent().build();
    }

    /**
     * Cached for a day. After a photo is replaced the frontend asks for {@code ?v=<imageReplacedAt>}, a new URL,
     * so the old photo is never shown from the cache.
     */
    @GetMapping("/{id}/image")
    public ResponseEntity<byte[]> image(@PathVariable String id) {
        ReceiptImage image = service.image(parseId(id));
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(image.contentType()))
                .cacheControl(CacheControl.maxAge(1, TimeUnit.DAYS).cachePrivate())
                .body(image.data());
    }

    private static UUID parseId(String id) {
        try {
            return UUID.fromString(id);
        } catch (IllegalArgumentException e) {
            throw new ReceiptNotFoundException();
        }
    }
}
