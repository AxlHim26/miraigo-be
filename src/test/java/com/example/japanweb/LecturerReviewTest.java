package com.example.japanweb;

import com.example.japanweb.config.RoleConstraintInitializer;
import com.example.japanweb.dto.request.jlpt.JlptParsedExamImportRequest;
import com.example.japanweb.entity.JlptContentStatus;
import com.example.japanweb.entity.JlptExam;
import com.example.japanweb.entity.JlptReviewStatus;
import com.example.japanweb.entity.User;
import com.example.japanweb.repository.JlptExamRepository;
import com.example.japanweb.repository.UserRepository;
import com.example.japanweb.service.JlptImportService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class LecturerReviewTest {

    @Autowired
    private MockMvc mvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private JlptExamRepository examRepository;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private JlptImportService importService;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private RoleConstraintInitializer roleConstraintInitializer;
    @Autowired
    private PasswordEncoder passwordEncoder;

    private static final String PASSWORD = "correct-horse-1";
    private final Map<String, String> tokens = new HashMap<>();

    private User learner;
    private User lecturer;
    private User admin;
    private JlptExam exam;

    @BeforeEach
    void setUp() {
        learner = user("review-learner", User.Role.USER);
        lecturer = user("review-lecturer", User.Role.LECTURER);
        admin = user("review-admin", User.Role.ADMIN);
        examRepository.findAll().forEach(existing -> {
            existing.resetReview();
            examRepository.save(existing);
        });
        exam = examRepository.findByContentStatus(JlptContentStatus.COMPLETE).get(0);
    }

    @Test
    void learnersSeeNothingThatNoLecturerHasApproved() throws Exception {
        mvc.perform(as(learner, get("/api/v1/jlpt/exams"))).andExpect(jsonPath("$.data").isEmpty());
        mvc.perform(as(learner, get("/api/v1/jlpt/exams/{id}", exam.getId()))).andExpect(status().is4xxClientError());
        mvc.perform(as(learner, post("/api/v1/jlpt/exams/{id}/attempts", exam.getId()))).andExpect(status().is4xxClientError());
        mvc.perform(as(learner, get("/api/v1/jlpt/practice")
                        .param("level", exam.getLevel()).param("sectionType", "LANGUAGE_KNOWLEDGE")))
                .andExpect(jsonPath("$.data").isEmpty());
    }

    @Test
    void anApprovedExamBecomesAvailableToLearners() throws Exception {
        JsonNode detail = data(mvc.perform(as(lecturer, get("/api/v1/lecturer/exams/{id}", exam.getId())))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(detail.at("/sections/0/questions/0/correctOptionKey").asText()).isNotBlank();

        mvc.perform(as(lecturer, review("APPROVED", null)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.reviewedBy").value("review-lecturer"));

        mvc.perform(as(learner, get("/api/v1/jlpt/exams"))).andExpect(jsonPath("$.data[0].id").value(exam.getId()));
        mvc.perform(as(learner, post("/api/v1/jlpt/exams/{id}/attempts", exam.getId()))).andExpect(status().isOk());
    }

    @Test
    void aRejectionNeedsAReasonAndKeepsTheExamHidden() throws Exception {
        mvc.perform(as(lecturer, review("REJECTED", " "))).andExpect(status().isBadRequest());
        mvc.perform(as(lecturer, review("PENDING", "later"))).andExpect(status().isBadRequest());
        mvc.perform(as(lecturer, review("REJECTED", "Câu 2 sai đáp án")))
                .andExpect(jsonPath("$.data.reviewComment").value("Câu 2 sai đáp án"));

        mvc.perform(as(learner, get("/api/v1/jlpt/exams"))).andExpect(jsonPath("$.data").isEmpty());
    }

    @Test
    void onlyLecturersMayReview() throws Exception {
        mvc.perform(as(learner, get("/api/v1/lecturer/exams"))).andExpect(status().isForbidden());
        mvc.perform(as(admin, review("APPROVED", null))).andExpect(status().isForbidden());
    }

    @Test
    void importingContentAsksForANewReview() {
        JlptExam empty = examRepository.save(JlptExam.builder()
                .code("N5-REVIEW-RESET").title("Import target").level("N5").examYear(2026).examMonth(1)
                .totalDurationMinutes(30).published(true).reviewStatus(JlptReviewStatus.APPROVED).build());

        JlptParsedExamImportRequest request = new JlptParsedExamImportRequest();
        request.setExamCode(empty.getCode());
        request.setSections(List.of());
        importService.importParsedExam(request);

        assertThat(examRepository.findById(empty.getId()).orElseThrow().getReviewStatus())
                .isEqualTo(JlptReviewStatus.PENDING);
        examRepository.deleteById(empty.getId());
    }

    @Test
    void anOlderDatabaseAcceptsTheLecturerRoleAfterStartup() {
        userRepository.deleteAll(userRepository.findAll().stream()
                .filter(user -> user.getRole() == User.Role.LECTURER).toList());
        jdbcTemplate.execute("alter table users drop constraint users_role_check");
        jdbcTemplate.execute("alter table users add constraint users_role_check check (role in ('USER', 'ADMIN'))");

        roleConstraintInitializer.run(null);

        assertThat(user("review-upgraded", User.Role.LECTURER).getId()).isNotNull();
    }

    private User user(String name, User.Role role) {
        return userRepository.findByUsername(name).orElseGet(() -> userRepository.save(User.builder()
                .username(name).email(name + "@example.com").passwordHash(passwordEncoder.encode(PASSWORD)).role(role).build()));
    }

    private MockHttpServletRequestBuilder review(String decision, String comment) throws Exception {
        var body = objectMapper.createObjectNode().put("decision", decision).put("comment", comment);
        return post("/api/v1/lecturer/exams/{id}/review", exam.getId())
                .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body));
    }

    private MockHttpServletRequestBuilder as(User user, MockHttpServletRequestBuilder request) throws Exception {
        String token = tokens.get(user.getUsername());
        if (token == null) {
            String body = objectMapper.writeValueAsString(objectMapper.createObjectNode()
                    .put("username", user.getUsername()).put("password", PASSWORD));
            token = data(mvc.perform(post("/api/v1/auth/authenticate").contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).get("token").asText();
            tokens.put(user.getUsername(), token);
        }
        return request.header("Authorization", "Bearer " + token);
    }

    private JsonNode data(String json) throws Exception {
        return objectMapper.readTree(json).get("data");
    }
}
