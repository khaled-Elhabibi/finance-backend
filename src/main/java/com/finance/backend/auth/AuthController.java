package com.finance.backend.auth;

import java.net.URI;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService service;
    private final SignupRateLimiter rateLimiter;
    private final SessionSignIn sessionSignIn;

    public AuthController(AuthService service, SignupRateLimiter rateLimiter, SessionSignIn sessionSignIn) {
        this.service = service;
        this.rateLimiter = rateLimiter;
        this.sessionSignIn = sessionSignIn;
    }

    /** What the sign-up and sign-in screens offer. Also the first call that hands out the CSRF cookie. */
    @GetMapping("/options")
    public AuthOptions options() {
        return new AuthOptions(service.signupEnabled());
    }

    /** Creates the account and signs it in on this session. */
    @PostMapping(path = "/signup", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<UserResponse> signup(@RequestBody SignupRequest body, HttpServletRequest request,
            HttpServletResponse response) {
        if (!service.signupEnabled()) {
            throw new SignupClosedException();
        }
        rateLimiter.tryAcquire(request.getRemoteAddr()).ifPresent(wait -> {
            throw new TooManySignupsException(wait);
        });
        User user = service.signUp(body);
        sessionSignIn.signIn(user.id(), request, response);
        return ResponseEntity.created(URI.create("/api/auth/me")).body(UserResponse.of(user));
    }

    /** The signed-in user, or 401. */
    @GetMapping("/me")
    public UserResponse me(@AuthenticationPrincipal SessionUser signedIn) {
        if (signedIn == null) {
            throw new NotSignedInException();
        }
        // The account may have been removed while the session lived on.
        return service.findById(signedIn.id()).map(UserResponse::of).orElseThrow(NotSignedInException::new);
    }

    public record AuthOptions(boolean signupEnabled) {
    }
}
