package com.finance.backend.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.logout.HttpStatusReturningLogoutSuccessHandler;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.web.csrf.CsrfToken;

/**
 * FIN-31: the app has one user (me), kept in memory. Everything under /api needs a session except sign-in and ping.
 * Sign-in is Spring's form login, answering with status codes instead of redirects, since the frontend is a SPA.
 */
@Configuration
public class SecurityConfig {

    @Bean
    UserDetailsService users(@Value("${app.auth.username}") String username,
            @Value("${app.auth.password-hash}") String passwordHash) {
        return new InMemoryUserDetailsManager(User.withUsername(username).password(passwordHash).build());
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        // Reads the {bcrypt} prefix of the configured hash.
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .authorizeHttpRequests(requests -> requests
                        .requestMatchers(HttpMethod.GET, "/api/ping", "/actuator/health").permitAll()
                        .anyRequest().authenticated())
                .formLogin(form -> form
                        .loginProcessingUrl("/api/auth/signin")
                        .successHandler((request, response, auth) -> response.setStatus(HttpStatus.NO_CONTENT.value()))
                        .failureHandler((request, response, e) -> response.setStatus(HttpStatus.UNAUTHORIZED.value()))
                        .permitAll())
                .logout(logout -> logout
                        .logoutUrl("/api/auth/signout")
                        .logoutSuccessHandler(new HttpStatusReturningLogoutSuccessHandler(HttpStatus.NO_CONTENT)))
                // Signed out: a plain 401, never a redirect to a login page.
                .exceptionHandling(errors -> errors.authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
                // XSRF-TOKEN cookie, sent back by the frontend in the X-XSRF-TOKEN header.
                .csrf(csrf -> csrf.spa())
                // Write that cookie on every response, so the frontend has it before its first POST.
                .addFilterAfter((request, response, chain) -> {
                    if (request.getAttribute(CsrfToken.class.getName()) instanceof CsrfToken token) {
                        token.getToken();
                    }
                    chain.doFilter(request, response);
                }, CsrfFilter.class)
                .httpBasic(AbstractHttpConfigurer::disable);
        return http.build();
    }
}
