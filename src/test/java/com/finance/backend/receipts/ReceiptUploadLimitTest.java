package com.finance.backend.receipts;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.util.LinkedMultiValueMap;

import com.finance.backend.TestcontainersConfiguration;
import com.finance.backend.auth.BrowserSession;

/** Runs a real server: multipart size limits are enforced by the container, not by MockMvc. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "app.storage.local-dir=${java.io.tmpdir}/finance-receipts-test")
@Import(TestcontainersConfiguration.class)
class ReceiptUploadLimitTest {

    @Value("${local.server.port}")
    int port;

    @Test
    void uploadOverServerLimitReturns400WithSizeMessage() {
        var parts = new LinkedMultiValueMap<String, Object>();
        parts.add("file", new ByteArrayResource(new byte[12 * 1024 * 1024]) {
            @Override
            public String getFilename() {
                return "big.jpg";
            }
        });

        var browser = new BrowserSession(port);
        browser.signIn("me", "test-password");
        var response = browser.send(HttpMethod.POST, "/api/receipts",
                spec -> spec.contentType(MediaType.MULTIPART_FORM_DATA).body(parts));

        assertThat(response.status()).isEqualTo(400);
        assertThat(response.body()).contains("File is larger than 10 MB.");
    }
}
