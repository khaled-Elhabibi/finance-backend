package com.finance.backend.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.matchesRegex;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Arrays;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.finance.backend.TestcontainersConfiguration;

import jakarta.servlet.http.Cookie;

/** The sign-up API against a real Postgres, with the real security filters, sessions and CSRF cookie. */
@SpringBootTest(properties = {
        "app.storage.type=local",
        "app.storage.local-dir=${java.io.tmpdir}/finance-signup-api-test",
        "app.auth.signup-enabled=true",
        "app.auth.signups-per-ip-per-hour=3"})
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class SignupApiTest {

    private static final String PASSWORD = "correct horse battery";
    private static final AtomicInteger IPS = new AtomicInteger();

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    /** Each test signs up from its own IP, so the rate limit only matters where a test wants it to. */
    private String ip;

    @BeforeEach
    void clean() {
        jdbc.sql("delete from spring_session").update();
        jdbc.sql("delete from users").update();
        jdbc.sql("delete from receipts").update();
        ip = "203.0.113." + IPS.incrementAndGet();
    }

    @Test
    void optionsSayWhetherSignupIsOpenAndHandOutTheCsrfCookie() throws Exception {
        MockHttpServletResponse res = mvc.perform(get("/api/auth/options"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.signupEnabled").value(true))
                .andReturn().getResponse();

        String cookie = setCookie(res, "XSRF-TOKEN");
        assertThat(cookie).doesNotContain("HttpOnly").contains("Path=/");
    }

    @Test
    void signupCreatesTheAccountAndSignsIn() throws Exception {
        MockHttpServletResponse res = mvc.perform(signup("  Me@Mail.com ", PASSWORD, " Khaled "))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isString())
                .andExpect(jsonPath("$.email").value("me@mail.com"))
                .andExpect(jsonPath("$.displayName").value("Khaled"))
                .andExpect(jsonPath("$.passwordHash").doesNotExist())
                .andReturn().getResponse();

        String sessionCookie = setCookie(res, "SESSION");
        assertThat(sessionCookie).contains("HttpOnly").contains("SameSite=Lax").contains("Path=/");

        mvc.perform(get("/api/auth/me").cookie(session(res)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("me@mail.com"))
                .andExpect(jsonPath("$.displayName").value("Khaled"));
    }

    @Test
    void theSessionIsStoredInPostgresUnderTheUserId() throws Exception {
        String id = signUpAndGetId("me@mail.com");

        String principal = jdbc.sql("select principal_name from spring_session").query(String.class).single();
        assertThat(principal).isEqualTo(id);
    }

    @Test
    void storesOnlyAPasswordHash() throws Exception {
        signUpAndGetId("me@mail.com");

        String hash = jdbc.sql("select password_hash from users").query(String.class).single();
        assertThat(hash).startsWith("{pbkdf2@SpringSecurity_v5_8}").doesNotContain(PASSWORD);
    }

    @Test
    void theSameEmailInAnotherCaseIsTaken() throws Exception {
        signUpAndGetId("me@mail.com");

        mvc.perform(signup("ME@mail.com", PASSWORD, "Someone"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("An account with this email already exists."))
                .andExpect(jsonPath("$.fieldErrors.email").value("An account with this email already exists."));
        assertThat(jdbc.sql("select count(*) from users").query(Integer.class).single()).isEqualTo(1);
    }

    @Test
    void invalidFieldsAreReportedTogether() throws Exception {
        mvc.perform(signup("not-an-email", "short", ""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Check the highlighted fields."))
                .andExpect(jsonPath("$.fieldErrors.email").value("Enter a valid email address."))
                .andExpect(jsonPath("$.fieldErrors.password").value("Use at least 10 characters."))
                .andExpect(jsonPath("$.fieldErrors.displayName").value("Enter your name."));
    }

    @Test
    void aBodyThatIsNotJsonIs400() throws Exception {
        mvc.perform(withCsrf(post("/api/auth/signup")).contentType(MediaType.APPLICATION_JSON).content("{nope"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void signupWithoutTheCsrfTokenIsRefused() throws Exception {
        mvc.perform(post("/api/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json("me@mail.com", PASSWORD, "Khaled")))
                .andExpect(status().isForbidden());
        assertThat(jdbc.sql("select count(*) from users").query(Integer.class).single()).isZero();
    }

    @Test
    void meIs401WhenSignedOut() throws Exception {
        mvc.perform(get("/api/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("You're not signed in."));
    }

    @Test
    void signingUpInAnExistingSessionGivesItANewId() throws Exception {
        MockHttpServletResponse first = mvc.perform(signup("one@mail.com", PASSWORD, "One"))
                .andExpect(status().isCreated()).andReturn().getResponse();
        Cookie oldSession = session(first);

        MockHttpServletResponse second = mvc.perform(signup("two@mail.com", PASSWORD, "Two").cookie(oldSession))
                .andExpect(status().isCreated()).andReturn().getResponse();

        assertThat(session(second).getValue()).isNotEqualTo(oldSession.getValue());
        mvc.perform(get("/api/auth/me").cookie(oldSession)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/auth/me").cookie(session(second)))
                .andExpect(jsonPath("$.email").value("two@mail.com"));
    }

    @Test
    void tooManySignupsFromOneIpAreRefused() throws Exception {
        for (int i = 0; i < 3; i++) {
            mvc.perform(signup("user" + i + "@mail.com", PASSWORD, "U")).andExpect(status().isCreated());
        }

        mvc.perform(signup("user9@mail.com", PASSWORD, "U"))
                .andExpect(status().isTooManyRequests())
                // An hour after the first attempt, which was a moment ago.
                .andExpect(header().string("Retry-After", matchesRegex("3599|3600")))
                .andExpect(jsonPath("$.message").value("Too many sign-ups from your network. Try again later."));

        ip = "198.51.100.1";
        mvc.perform(signup("user9@mail.com", PASSWORD, "U")).andExpect(status().isCreated());
    }

    @Test
    void receiptChangesNeedTheCsrfTokenToo() throws Exception {
        String path = "/api/receipts/" + UUID.randomUUID();
        mvc.perform(delete(path)).andExpect(status().isForbidden());
        mvc.perform(withCsrf(delete(path))).andExpect(status().isNotFound());
    }

    @Test
    void receiptImagesKeepTheirCacheHeader() throws Exception {
        MockMultipartFile jpg = new MockMultipartFile("file", "r.jpg", "image/jpeg", new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 1});
        String id = UUID.fromString(com.jayway.jsonpath.JsonPath.read(
                mvc.perform(withCsrf(multipart("/api/receipts").file(jpg)))
                        .andExpect(status().isCreated())
                        .andReturn().getResponse().getContentAsString(), "$.id")).toString();

        mvc.perform(get("/api/receipts/" + id + "/image"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "max-age=86400, private"));
    }

    // --- helpers ---

    private String signUpAndGetId(String email) throws Exception {
        String body = mvc.perform(signup(email, PASSWORD, "Khaled"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return com.jayway.jsonpath.JsonPath.read(body, "$.id");
    }

    private MockHttpServletRequestBuilder signup(String email, String password, String name) throws Exception {
        return withCsrf(post("/api/auth/signup"))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(email, password, name));
    }

    /** What the frontend does: read the XSRF-TOKEN cookie from a GET and echo it in the header. */
    private <B extends AbstractMockHttpServletRequestBuilder<B>> B withCsrf(B request) throws Exception {
        MockHttpServletResponse res = mvc.perform(get("/api/auth/options")).andReturn().getResponse();
        String token = cookieValue(setCookie(res, "XSRF-TOKEN"));
        return request.cookie(new Cookie("XSRF-TOKEN", token))
                .header("X-XSRF-TOKEN", token)
                .header("X-Forwarded-For", ip);
    }

    private static Cookie session(MockHttpServletResponse res) {
        return new Cookie("SESSION", cookieValue(setCookie(res, "SESSION")));
    }

    private static String setCookie(MockHttpServletResponse res, String name) {
        return res.getHeaders("Set-Cookie").stream()
                .filter(c -> c.startsWith(name + "="))
                .findFirst()
                .orElseThrow(() -> new AssertionError("no " + name + " cookie in " + res.getHeaders("Set-Cookie")));
    }

    private static String cookieValue(String setCookie) {
        return Arrays.stream(setCookie.split(";")).findFirst().orElseThrow().split("=", 2)[1];
    }

    private static String json(String email, String password, String name) {
        return """
                {"email": %s, "password": %s, "displayName": %s}""".formatted(quote(email), quote(password), quote(name));
    }

    private static String quote(String s) {
        return s == null ? "null" : "\"" + s.replace("\"", "\\\"") + "\"";
    }
}
