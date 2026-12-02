package br.gov.quixada.sports.security.config;

import br.gov.quixada.sports.security.auth.UserRepository;
import br.gov.quixada.sports.security.jwt.JwtService;
import br.gov.quixada.sports.security.users.User;
import br.gov.quixada.sports.security.users.UserRole;
import br.gov.quixada.sports.security.users.UserStatus;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@DisplayName("Security authorization bypass regression")
class SecurityAuthorizationBypassTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JwtService jwtService;

    @Autowired
    @Qualifier("jwtAuthenticationFilterRegistration")
    private FilterRegistrationBean<JwtAuthenticationFilter> jwtFilterRegistration;

    private String userToken;
    private String adminToken;
    private String superadminToken;

    @BeforeEach
    void setUp() {
        var regularUser = userRepository.saveAndFlush(
                new User("secuser", "sec-user@test.local", "encoded", UserRole.USER));
        regularUser.setStatus(UserStatus.ACTIVE);
        userToken = jwtService.generateToken(regularUser);

        var adminUser = userRepository.saveAndFlush(
                new User("secadmin", "sec-admin@test.local", "encoded", UserRole.ADMIN));
        adminUser.setStatus(UserStatus.ACTIVE);
        adminToken = jwtService.generateToken(adminUser);

        var superUser = userRepository.saveAndFlush(
                new User("secsuper", "sec-super@test.local", "encoded", UserRole.SUPERADMIN));
        superUser.setStatus(UserStatus.ACTIVE);
        superadminToken = jwtService.generateToken(superUser);
    }

    @AfterEach
    void tearDown() {
        userRepository.deleteAll();
    }

    @Test
    @DisplayName("USER role can read /v1 resources but is denied on /v1 writes and non-canonical version prefixes")
    void userCannotBypassAuthorizationViaAlternateVersionPaths() throws Exception {
        mockMvc.perform(get("/v1/athletes")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
                .andExpect(status().isOk());

        for (String path : new String[]{"/v1/athletes", "/v1.0/athletes", "/v01/athletes", "/vx/athletes"}) {
            mockMvc.perform(post(path)
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{}"))
                    .andExpect(status().isForbidden());
        }

        for (String path : new String[]{
                "/v1/users", "/v1.0/users", "/v01/users",
                "/v1/users/audit", "/v1.0/users/audit", "/v01/users/audit/export"
        }) {
            mockMvc.perform(get(path)
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
                    .andExpect(status().isForbidden());
        }
    }

    @Test
    @DisplayName("unauthenticated requests on non-canonical version prefixes return 401")
    void unauthenticatedAlternateVersionPathsReturn401() throws Exception {
        mockMvc.perform(post("/v1.0/athletes")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/v01/users/audit"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("ADMIN can read /v1/users but cannot access audit endpoints via /v1 or alternate version prefixes")
    void adminCannotAccessAuditViaAlternateVersionPaths() throws Exception {
        mockMvc.perform(get("/v1/users")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk());

        mockMvc.perform(get("/v1/users/audit")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/v1.0/users/audit")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("SUPERADMIN can access /v1/users/audit and non-canonical prefixes are denied")
    void superadminUsesCanonicalPathOnly() throws Exception {
        mockMvc.perform(get("/v1/users/audit")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + superadminToken))
                .andExpect(status().isOk());

        mockMvc.perform(get("/v1.0/users/audit")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + superadminToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/v01/users/audit")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + superadminToken))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("JwtAuthenticationFilter servlet auto-registration is disabled to avoid duplicate execution")
    void jwtFilterServletAutoRegistrationIsDisabled() {
        assertThat(jwtFilterRegistration.isEnabled()).isFalse();
    }
}