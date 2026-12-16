package com.finance.backend.auth;

import java.net.HttpCookie;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;

/**
 * Talks to a real running server the way the frontend does: keeps cookies, echoes the XSRF-TOKEN cookie in the
 * X-XSRF-TOKEN header, and signs in through {@code POST /api/auth/signin}.
 */
public class BrowserSession {

    public record Response(int status, Map<String, String> setCookies, String body) {
    }

    private final RestClient client;
    private final Map<String, String> cookies = new LinkedHashMap<>();

    public BrowserSession(int port) {
        this.client = RestClient.create("http://localhost:" + port);
    }

    public Map<String, String> cookies() {
        return cookies;
    }

    public Response get(String path) {
        return send(HttpMethod.GET, path, spec -> {
        });
    }

    public Response postJson(String path, String json) {
        return send(HttpMethod.POST, path, spec -> spec.contentType(MediaType.APPLICATION_JSON).body(json));
    }

    public Response signIn(String username, String password) {
        if (!cookies.containsKey("XSRF-TOKEN")) {
            get("/api/ping");
        }
        return send(HttpMethod.POST, "/api/auth/signin", spec -> spec.contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body("username=" + username + "&password=" + password));
    }

    public Response send(HttpMethod method, String path, Consumer<RestClient.RequestBodySpec> customize) {
        RestClient.RequestBodySpec spec = client.method(method).uri(path);
        if (!cookies.isEmpty()) {
            spec.header(HttpHeaders.COOKIE, cookies.entrySet().stream()
                    .map(e -> e.getKey() + "=" + e.getValue()).collect(Collectors.joining("; ")));
        }
        if (cookies.containsKey("XSRF-TOKEN")) {
            spec.header("X-XSRF-TOKEN", cookies.get("XSRF-TOKEN"));
        }
        customize.accept(spec);
        return spec.exchange((req, res) -> {
            Map<String, String> set = new LinkedHashMap<>();
            List<String> headers = res.getHeaders().get(HttpHeaders.SET_COOKIE);
            if (headers != null) {
                for (String header : headers) {
                    for (HttpCookie cookie : HttpCookie.parse(header)) {
                        set.put(cookie.getName(), cookie.getValue());
                        if (cookie.getMaxAge() == 0) {
                            cookies.remove(cookie.getName());
                        } else {
                            cookies.put(cookie.getName(), cookie.getValue());
                        }
                    }
                }
            }
            return new Response(res.getStatusCode().value(), set, res.bodyTo(String.class));
        });
    }
}
