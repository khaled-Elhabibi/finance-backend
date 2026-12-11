package com.finance.backend.auth;

import java.time.Clock;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);

    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final AuthProperties properties;
    private final Clock clock;

    public AuthService(UserRepository users, PasswordEncoder passwordEncoder, AuthProperties properties, Clock clock) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.properties = properties;
        this.clock = clock;
    }

    public boolean signupEnabled() {
        return properties.signupEnabled();
    }

    /** Creates the account. Throws when sign-up is closed, a field is wrong, or the email is taken. */
    public User signUp(SignupRequest request) {
        if (!signupEnabled()) {
            throw new SignupClosedException();
        }
        ValidSignup signup = SignupValidator.validate(request);
        User user = new User(UUID.randomUUID(), signup.email(), signup.displayName(),
                passwordEncoder.encode(signup.password()), clock.instant());
        try {
            users.insert(user);
        } catch (DuplicateKeyException e) {
            throw new EmailTakenException();
        }
        log.info("New account {}", user.id());
        return user;
    }

    public Optional<User> findById(UUID id) {
        return users.findById(id);
    }
}
