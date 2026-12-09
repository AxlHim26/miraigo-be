package com.example.japanweb;

import com.example.japanweb.entity.User;
import com.example.japanweb.repository.JlptExamRepository;
import com.example.japanweb.repository.UserRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Operations and internal figures that ordinary or anonymous callers must not reach. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class AdminOnlyEndpointsTest {

    private static final String PASSWORD = "correct-horse-1";
    private static final String EXAM = """
            {"title":"Spam","level":"N5","sections":[]}""";

    @Autowired
    private MockMvc mvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private JlptExamRepository examRepository;
    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    void learnersCannotImportExams() throws Exception {
        long before = examRepository.count();

        mvc.perform(post("/api/v1/jlpt/community-exams/import")
                        .header("Authorization", "Bearer " + signIn("endpoint-learner", User.Role.USER))
                        .contentType(MediaType.APPLICATION_JSON).content(EXAM))
                .andExpect(status().isForbidden());

        assertThat(examRepository.count()).isEqualTo(before);
    }

    @Test
    void metricsAreOnlyForAdministrators() throws Exception {
        String learner = signIn("endpoint-learner", User.Role.USER);
        String admin = signIn("endpoint-admin", User.Role.ADMIN);

        mvc.perform(get("/actuator/metrics")).andExpect(status().isUnauthorized());
        mvc.perform(get("/actuator/prometheus")).andExpect(status().isUnauthorized());
        mvc.perform(get("/actuator/metrics").header("Authorization", "Bearer " + learner))
                .andExpect(status().isForbidden());
        mvc.perform(get("/actuator/metrics").header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk());
    }

    @Test
    void theHealthCheckStaysPublic() throws Exception {
        int code = mvc.perform(get("/actuator/health")).andReturn().getResponse().getStatus();

        // 503 when an optional dependency such as mail is absent in tests; what matters is no sign-in.
        assertThat(code).isIn(200, 503);
    }

    private String signIn(String name, User.Role role) throws Exception {
        if (userRepository.findByUsername(name).isEmpty()) {
            userRepository.save(User.builder().username(name).email(name + "@example.com")
                    .passwordHash(passwordEncoder.encode(PASSWORD)).role(role).build());
        }
        String body = objectMapper.writeValueAsString(
                objectMapper.createObjectNode().put("username", name).put("password", PASSWORD));
        String json = mvc.perform(post("/api/v1/auth/authenticate").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(json).at("/data/token").asText();
    }
}
