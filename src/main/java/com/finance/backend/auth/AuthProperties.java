package com.finance.backend.auth;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * {@code app.auth.*}.
 *
 * @param signupEnabled whether new accounts can be created (env {@code SIGNUP_ENABLED}, off by default)
 * @param signupsPerIpPerHour sign-up attempts allowed per client IP per rolling hour
 * @param sessionCookieSecure whether the session cookie is only sent over HTTPS (env {@code SESSION_COOKIE_SECURE})
 */
@ConfigurationProperties("app.auth")
public record AuthProperties(boolean signupEnabled, int signupsPerIpPerHour, boolean sessionCookieSecure) {
}
