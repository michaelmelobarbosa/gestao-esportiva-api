package br.gov.quixada.sports.security.auth;

import br.gov.quixada.sports.security.jwt.RefreshTokenRepository;
import br.gov.quixada.sports.security.users.User;
import br.gov.quixada.sports.security.users.UserRole;
import br.gov.quixada.sports.security.users.UserStatus;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@DisplayName("Auth cookie flow integration")
class AuthCookieFlowIntegrationTest {

    private static final String EMAIL = "cookie-flow@quixada.gov.br";
    private static final String PASSWORD = "strongPassword123";
    private static final String LOGIN_PAYLOAD = """
            {"email":"cookie-flow@quixada.gov.br","password":"strongPassword123"}
            """;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private RefreshTokenRepository refreshTokenRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        var user = new User("cookieuser", EMAIL, passwordEncoder.encode(PASSWORD), UserRole.ADMIN);
        user.setStatus(UserStatus.ACTIVE);
        userRepository.saveAndFlush(user);
    }

    @AfterEach
    void tearDown() {
        refreshTokenRepository.deleteAll();
        userRepository.deleteAll();
    }

    @Test
    @DisplayName("should complete login, /me, cookie rotation, reuse detection, and logout")
    void shouldCompleteFullAuthCookieFlow() throws Exception {
        mockMvc.perform(get("/v1/auth/me"))
                .andExpect(status().isUnauthorized());

        MvcResult loginResult = mockMvc.perform(post("/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(LOGIN_PAYLOAD))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.SET_COOKIE, allOf(
                        containsString("refresh_token="),
                        containsString("HttpOnly"),
                        containsString("Path=/v1/auth"),
                        containsString("SameSite=Lax")
                )))
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andExpect(jsonPath("$.refreshToken").doesNotExist())
                .andExpect(jsonPath("$.user.email").value(EMAIL))
                .andExpect(jsonPath("$.user.username").value("cookieuser"))
                .andExpect(jsonPath("$.user.role").value("ADMIN"))
                .andReturn();

        String accessToken = extractAccessToken(loginResult);
        String initialRefreshCookie = extractCookieValue(loginResult);

        mockMvc.perform(get("/v1/auth/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(EMAIL))
                .andExpect(jsonPath("$.username").value("cookieuser"))
                .andExpect(jsonPath("$.role").value("ADMIN"))
                .andExpect(jsonPath("$.status").value("ACTIVE"));

        MvcResult refreshResult = mockMvc.perform(post("/v1/auth/refresh")
                        .cookie(new Cookie("refresh_token", initialRefreshCookie)))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.SET_COOKIE, allOf(
                        containsString("refresh_token="),
                        containsString("HttpOnly"),
                        containsString("Path=/v1/auth"),
                        containsString("SameSite=Lax")
                )))
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andExpect(jsonPath("$.refreshToken").doesNotExist())
                .andExpect(jsonPath("$.user.email").value(EMAIL))
                .andReturn();

        String rotatedAccessToken = extractAccessToken(refreshResult);
        String rotatedRefreshCookie = extractCookieValue(refreshResult);
        assertThat(rotatedRefreshCookie).isNotEqualTo(initialRefreshCookie);

        // Reuse of the previously rotated refresh token must fail, clear cookie, and revoke tokenVersion
        mockMvc.perform(post("/v1/auth/refresh")
                        .cookie(new Cookie("refresh_token", initialRefreshCookie)))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.SET_COOKIE, allOf(
                        containsString("refresh_token="),
                        containsString("Max-Age=0")
                )));

        mockMvc.perform(get("/v1/auth/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + rotatedAccessToken))
                .andExpect(status().isUnauthorized());

        // Fresh login followed by logout revokes session and clears cookie
        MvcResult secondLogin = mockMvc.perform(post("/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(LOGIN_PAYLOAD))
                .andExpect(status().isOk())
                .andReturn();

        String secondAccessToken = extractAccessToken(secondLogin);
        String secondRefreshCookie = extractCookieValue(secondLogin);

        mockMvc.perform(post("/v1/auth/logout")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + secondAccessToken))
                .andExpect(status().isNoContent())
                .andExpect(header().string(HttpHeaders.SET_COOKIE, allOf(
                        containsString("refresh_token="),
                        containsString("Path=/v1/auth"),
                        containsString("Max-Age=0")
                )));

        mockMvc.perform(post("/v1/auth/refresh")
                        .cookie(new Cookie("refresh_token", secondRefreshCookie)))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("Max-Age=0")));
    }

    private String extractAccessToken(MvcResult result) throws Exception {
        var tree = objectMapper.readTree(result.getResponse().getContentAsString());
        return tree.get("token").asString();
    }

    private String extractCookieValue(MvcResult result) {
        String setCookie = result.getResponse().getHeader(HttpHeaders.SET_COOKIE);
        assertThat(setCookie).isNotNull();
        String firstPart = setCookie.split(";", 2)[0];
        int eqIndex = firstPart.indexOf('=');
        assertThat(eqIndex).isGreaterThan(0);
        return firstPart.substring(eqIndex + 1);
    }
}
