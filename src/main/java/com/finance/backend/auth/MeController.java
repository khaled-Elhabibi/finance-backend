package com.finance.backend.auth;

import java.security.Principal;
import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Lets the frontend ask whether it is signed in: 200 with the username, or 401. */
@RestController
public class MeController {

    @GetMapping("/api/auth/me")
    Map<String, String> me(Principal principal) {
        return Map.of("username", principal.getName());
    }
}
