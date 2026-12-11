package com.finance.backend.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;

import com.finance.backend.TestcontainersConfiguration;

/** No SIGNUP_ENABLED: sign-up is closed, which is how production starts. */
@SpringBootTest(properties = "app.storage.type=local")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class SignupClosedApiTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    @Test
    void signupIsClosedByDefault() throws Exception {
        mvc.perform(get("/api/auth/options"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.signupEnabled").value(false));

        mvc.perform(post("/api/auth/signup").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"me@mail.com\",\"password\":\"correct horse\",\"displayName\":\"Me\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Sign-up is closed for now."));

        assertThat(jdbc.sql("select count(*) from users").query(Integer.class).single()).isZero();
    }
}
