package com.finance.backend.auth;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

import com.finance.backend.TestcontainersConfiguration;

/** FIN-31 against a real server, cookies and all. The test user is in src/test/resources/config. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = "app.storage.type=local")
@Import(TestcontainersConfiguration.class)
class AuthTest {

    @Value("${local.server.port}")
    int port;

    @Test
    void apiIsClosedUntilISignIn() {
        var browser = new BrowserSession(port);
        assertThat(browser.get("/api/ping").status()).isEqualTo(200);
        assertThat(browser.get("/api/receipts").status()).isEqualTo(401);
        assertThat(browser.get("/api/auth/me").status()).isEqualTo(401);

        assertThat(browser.signIn("me", "test-password").status()).isEqualTo(204);

        assertThat(browser.get("/api/receipts").status()).isEqualTo(200);
        assertThat(browser.get("/api/auth/me").body()).contains("\"username\":\"me\"");
    }

    @Test
    void wrongPasswordIs401() {
        var browser = new BrowserSession(port);
        assertThat(browser.signIn("me", "wrong").status()).isEqualTo(401);
        assertThat(browser.get("/api/receipts").status()).isEqualTo(401);
    }

    @Test
    void postWithoutCsrfTokenIsRefused() {
        var browser = new BrowserSession(port);
        browser.signIn("me", "test-password");
        browser.cookies().remove("XSRF-TOKEN");

        assertThat(browser.postJson("/api/transactions", "{}").status()).isEqualTo(403);
    }

    @Test
    void signOutEndsTheSession() {
        var browser = new BrowserSession(port);
        browser.signIn("me", "test-password");

        assertThat(browser.postJson("/api/auth/signout", "").status()).isEqualTo(204);
        assertThat(browser.get("/api/receipts").status()).isEqualTo(401);
    }
}
