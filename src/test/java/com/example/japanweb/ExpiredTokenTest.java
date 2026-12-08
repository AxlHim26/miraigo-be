package com.example.japanweb;

import com.example.japanweb.config.properties.JwtProperties;
import com.example.japanweb.entity.User;
import com.example.japanweb.repository.UserRepository;
import com.example.japanweb.security.JwtService;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.Duration;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** A client can only renew its session if a dead access token is answered with 401. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class ExpiredTokenTest {

    private static final String COOKIE = "nm_refresh_token";
    private static final String PASSWORD = "correct-horse-1";

    @Autowired
    private MockMvc mvc;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private JwtProperties jwtProperties;
    @Autowired
    private ObjectMapper objectMapper;

    private User user;

    @BeforeEach
    void createUser() {
        user = userRepository.findByUsername("token-test").orElseGet(() -> userRepository.save(User.builder()
                .username("token-test")
                .email("token-test@example.com")
                .passwordHash(passwordEncoder.encode(PASSWORD))
                .build()));
    }

    @Test
    void requestsWithoutAUsableTokenAreAnsweredWith401() throws Exception {
        mvc.perform(get("/api/v1/users/me")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/users/me").header("Authorization", "Bearer not-a-token"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/users/me").header("Authorization", "Bearer " + expiredAccessToken()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("1003"));
    }

    @Test
    void anExpiredSessionCanBeRenewedWithTheRefreshCookie() throws Exception {
        // The app attaches its stored token to every request, including the sign-in itself.
        Cookie refreshCookie = signIn(expiredAccessToken()).getResponse().getCookie(COOKIE);

        MvcResult refreshed = mvc.perform(post("/api/v1/auth/refresh").cookie(refreshCookie))
                .andExpect(status().isOk())
                .andReturn();
        String token = objectMapper.readTree(refreshed.getResponse().getContentAsString()).at("/data/token").asText();

        assertThat(token).isNotBlank();
        mvc.perform(get("/api/v1/users/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
    }

    @Test
    void anExpiredRefreshTokenIsAnsweredWith401() throws Exception {
        mvc.perform(post("/api/v1/auth/refresh").cookie(new Cookie(COOKIE, expiredRefreshToken())))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void aSignedInLearnerStillGets403OnAdminEndpoints() throws Exception {
        String token = objectMapper.readTree(signIn(null).getResponse().getContentAsString()).at("/data/token").asText();

        mvc.perform(get("/api/v1/admin/users").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
    }

    private MvcResult signIn(String staleToken) throws Exception {
        var request = post("/api/v1/auth/authenticate")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"token-test\",\"password\":\"" + PASSWORD + "\"}");
        if (staleToken != null) {
            request.header("Authorization", "Bearer " + staleToken);
        }
        return mvc.perform(request).andExpect(status().isOk()).andReturn();
    }

    private String expiredAccessToken() {
        return expiredTokens().generateAccessToken(user, UUID.randomUUID().toString());
    }

    private String expiredRefreshToken() {
        return expiredTokens().generateRefreshToken(user, UUID.randomUUID().toString());
    }

    /** Signs with the application's own key, but with a lifetime that ended a minute ago. */
    private JwtService expiredTokens() {
        JwtProperties past = new JwtProperties();
        past.setSecretKey(jwtProperties.getSecretKey());
        past.setAccessTokenExpiration(Duration.ofMinutes(-1));
        past.setRefreshTokenExpiration(Duration.ofMinutes(-1));
        JwtService service = new JwtService(past);
        service.init();
        return service;
    }
}
