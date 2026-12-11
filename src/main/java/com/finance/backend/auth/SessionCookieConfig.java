package com.finance.backend.auth;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.session.web.http.CookieSerializer;
import org.springframework.session.web.http.DefaultCookieSerializer;

/**
 * The {@code SESSION} cookie, set here rather than through {@code server.servlet.session.cookie.*}: those properties
 * did not reach Spring Session's cookie (SignupApiTest checks the attributes).
 */
@Configuration
public class SessionCookieConfig {

    @Bean
    CookieSerializer cookieSerializer(AuthProperties properties) {
        boolean secure = properties.sessionCookieSecure();
        DefaultCookieSerializer serializer = new DefaultCookieSerializer();
        serializer.setCookieName("SESSION");
        serializer.setCookiePath("/");
        serializer.setUseHttpOnlyCookie(true);
        serializer.setSameSite("Lax");
        // Only over HTTPS, once FIN-11 is done (env SESSION_COOKIE_SECURE=true).
        serializer.setUseSecureCookie(secure);
        return serializer;
    }
}
