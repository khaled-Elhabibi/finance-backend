package com.finance.backend.auth;

import java.util.Map;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.crypto.password.DelegatingPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.crypto.password.Pbkdf2PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
@EnableConfigurationProperties(AuthProperties.class)
public class SecurityConfig {

    private static final String PASSWORD_ENCODING = "pbkdf2@SpringSecurity_v5_8";

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                // Everything stays open until FIN-19 requires a session.
                .authorizeHttpRequests(requests -> requests.anyRequest().permitAll())
                // For every non-GET request: the XSRF-TOKEN cookie, echoed by the frontend in X-XSRF-TOKEN.
                .csrf(csrf -> csrf.spa())
                // A JSON API: no login page, no basic auth prompt, no default /logout.
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable);
        return http.build();
    }

    /**
     * PBKDF2 rather than bcrypt: Spring's bcrypt refuses passwords over 72 bytes, and up to 128 characters are allowed.
     * The {@code {id}} prefix in each stored hash lets the algorithm change later without breaking old hashes.
     */
    @Bean
    PasswordEncoder passwordEncoder() {
        return new DelegatingPasswordEncoder(PASSWORD_ENCODING,
                Map.of(PASSWORD_ENCODING, Pbkdf2PasswordEncoder.defaultsForSpringSecurity_v5_8()));
    }
}
