package com.finance.backend.auth;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;

import com.finance.backend.config.SecurityConfig;

/**
 * For API tests that aren't about auth: every MockMvc request runs as the signed-in user (per request, so it also
 * holds on other threads) and carries a valid CSRF
 * token, so the tests keep exercising their own endpoint. Also loads {@link SecurityConfig} into {@code @WebMvcTest}
 * slices, so they run with the real filter chain rather than Spring Boot's default one.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@Import({SecurityConfig.class, SignedIn.CsrfOnEveryRequest.class})
public @interface SignedIn {

    @TestConfiguration(proxyBeanMethods = false)
    class CsrfOnEveryRequest {

        @Bean
        MockMvcBuilderCustomizer csrfOnEveryRequest() {
            return builder -> builder.defaultRequest(get("/").with(user("me")).with(csrf()));
        }
    }
}
