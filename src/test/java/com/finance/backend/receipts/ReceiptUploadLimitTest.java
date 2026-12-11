package com.finance.backend.receipts;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;

import com.finance.backend.TestcontainersConfiguration;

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

        // Like the frontend: the CSRF token from the XSRF-TOKEN cookie, echoed in the header. Without the header the
        // CSRF filter would look for a form parameter and parse the oversized body itself.
        RestClient client = RestClient.create("http://localhost:" + port);
        String token = client.get().uri("/api/auth/options")
                .exchange((req, res) -> res.getHeaders().get(HttpHeaders.SET_COOKIE).stream()
                        .filter(c -> c.startsWith("XSRF-TOKEN="))
                        .map(c -> c.substring("XSRF-TOKEN=".length(), c.indexOf(';')))
                        .findFirst().orElseThrow());

        var response = client
                .post().uri("/api/receipts")
                .header(HttpHeaders.COOKIE, "XSRF-TOKEN=" + token)
                .header("X-XSRF-TOKEN", token)
                .contentType(MediaType.MULTIPART_FORM_DATA)
                .body(parts)
                .exchange((req, res) -> new Result(res.getStatusCode(), res.bodyTo(String.class)));

        assertThat(response.status().value()).isEqualTo(400);
        assertThat(response.body()).contains("File is larger than 10 MB.");
    }

    record Result(HttpStatusCode status, String body) {}
}
