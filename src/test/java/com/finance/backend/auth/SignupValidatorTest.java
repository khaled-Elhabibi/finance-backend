package com.finance.backend.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;

import java.util.Map;

import org.junit.jupiter.api.Test;

class SignupValidatorTest {

    private static final String PASSWORD = "correct horse";

    @Test
    void trimsNameAndEmailAndLowerCasesEmail() {
        ValidSignup valid = SignupValidator.validate(new SignupRequest("  Me@Mail.COM ", PASSWORD, "  Khaled  "));

        assertThat(valid.email()).isEqualTo("me@mail.com");
        assertThat(valid.displayName()).isEqualTo("Khaled");
        assertThat(valid.password()).isEqualTo(PASSWORD);
    }

    @Test
    void keepsSpacesInThePassword() {
        assertThat(SignupValidator.validate(new SignupRequest("a@b.co", "  ten chars ", "A")).password())
                .isEqualTo("  ten chars ");
    }

    @Test
    void reportsEveryMissingField() {
        assertThat(errors(new SignupRequest(null, null, null))).containsExactlyInAnyOrderEntriesOf(Map.of(
                "email", "Enter your email.",
                "password", "Enter a password.",
                "displayName", "Enter your name."));
        assertThat(errors(new SignupRequest(" ", "", "  "))).containsOnlyKeys("email", "password", "displayName");
    }

    @Test
    void rejectsInvalidEmails() {
        for (String email : new String[] {"plain", "a@b", "a b@c.de", "@c.de", "a@.de", "a@b.c@d.ee"}) {
            assertThat(errors(new SignupRequest(email, PASSWORD, "A")))
                    .as(email)
                    .containsExactly(Map.entry("email", "Enter a valid email address."));
        }
    }

    @Test
    void rejectsEmailsLongerThan254Characters() {
        String email = "a".repeat(245) + "@mail.com"; // 254
        assertThat(SignupValidator.validate(new SignupRequest(email, PASSWORD, "A")).email()).isEqualTo(email);
        assertThat(errors(new SignupRequest("a" + email, PASSWORD, "A"))).containsKey("email");
    }

    @Test
    void passwordMustBe10To128Characters() {
        assertThat(errors(new SignupRequest("a@b.co", "123456789", "A")))
                .containsExactly(Map.entry("password", "Use at least 10 characters."));
        assertThat(SignupValidator.validate(new SignupRequest("a@b.co", "1234567890", "A"))).isNotNull();
        assertThat(SignupValidator.validate(new SignupRequest("a@b.co", "x".repeat(128), "A"))).isNotNull();
        assertThat(errors(new SignupRequest("a@b.co", "x".repeat(129), "A")))
                .containsExactly(Map.entry("password", "Use at most 128 characters."));
    }

    @Test
    void countsCharactersNotUtf16Units() {
        // 10 emoji are 20 UTF-16 units but 10 characters.
        assertThat(SignupValidator.validate(new SignupRequest("a@b.co", "😀".repeat(10), "A"))).isNotNull();
        assertThat(errors(new SignupRequest("a@b.co", "😀".repeat(9), "A"))).containsKey("password");
        assertThat(SignupValidator.validate(new SignupRequest("a@b.co", PASSWORD, "😀".repeat(80)))).isNotNull();
    }

    @Test
    void nameIsAtMost80Characters() {
        assertThat(errors(new SignupRequest("a@b.co", PASSWORD, "x".repeat(81))))
                .containsExactly(Map.entry("displayName", "Use at most 80 characters."));
    }

    private static Map<String, String> errors(SignupRequest request) {
        try {
            SignupValidator.validate(request);
        } catch (InvalidSignupException e) {
            return e.fieldErrors();
        }
        return fail("expected an InvalidSignupException for " + request);
    }
}
