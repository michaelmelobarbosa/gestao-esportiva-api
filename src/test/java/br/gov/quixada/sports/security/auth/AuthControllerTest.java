package br.gov.quixada.sports.security.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.gov.quixada.sports.security.auth.exception.EmailAlreadyRegisteredException;
import br.gov.quixada.sports.security.auth.exception.InvalidRefreshTokenException;
import br.gov.quixada.sports.security.config.AuthCookieProperties;
import br.gov.quixada.sports.security.jwt.JwtService;
import br.gov.quixada.sports.security.jwt.RefreshTokenService;
import br.gov.quixada.sports.security.jwt.TokenProperties;
import br.gov.quixada.sports.security.users.User;
import br.gov.quixada.sports.security.users.UserDetailsAdapter;
import br.gov.quixada.sports.security.users.UserMapper;
import br.gov.quixada.sports.security.users.UserRole;
import br.gov.quixada.sports.security.users.UserStatus;
import br.gov.quixada.sports.security.users.dto.RegisterRequest;
import br.gov.quixada.sports.security.users.dto.UserResponse;
import br.gov.quixada.sports.support.ControllerTestSupport;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Duration;
import java.util.Optional;

@ExtendWith(MockitoExtension.class)
@DisplayName("AuthController")
class AuthControllerTest {

    private static final String LOGIN_JSON = """
            {"email":"john@example.com","password":"password123"}
            """;

    private static final String REGISTER_JSON = """
            {"username":"john","email":"john@example.com","password":"password123"}
            """;

    @Mock
    private AuthService authService;

    @Mock
    private AuthenticationManager authenticationManager;

    @Mock
    private JwtService jwtService;

    @Mock
    private RefreshTokenService refreshTokenService;

    @Mock
    private LoginRateLimiter loginRateLimiter;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        var cookieProperties = new AuthCookieProperties("refresh_token", "/v1/auth", "Lax", false, "");
        var tokenProperties = new TokenProperties(
                "segredo-de-teste-nao-usar-em-producao",
                "sports-management-api",
                Duration.ofMinutes(15),
                Duration.ofDays(7)
        );
        var cookieService = new RefreshTokenCookieService(cookieProperties, tokenProperties);
        UserMapper userMapper = user -> new UserResponse(
                user.getId(), user.getUsername(), user.getEmail(), user.getRole(), user.getStatus());

        var controller = new AuthController(
                authService,
                authenticationManager,
                jwtService,
                refreshTokenService,
                cookieService,
                userMapper,
                loginRateLimiter
        );
        mockMvc = ControllerTestSupport.mockMvc(controller);
        lenient().when(loginRateLimiter.attempt(any(), any())).thenReturn(Optional.empty());
        lenient().when(loginRateLimiter.attemptRefresh(any())).thenReturn(Optional.empty());
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Nested
    @DisplayName("login")
    class Login {

        @Test
        @DisplayName("should authenticate using the email, return access token and user, and set HttpOnly refresh cookie")
        void shouldAuthenticateWithEmail() throws Exception {
            var user = new User(1L, "john", "john@example.com", "hash", UserRole.USER, UserStatus.ACTIVE);
            var userDetails = new UserDetailsAdapter(user);
            var authentication = new UsernamePasswordAuthenticationToken(userDetails, null, userDetails.getAuthorities());
            when(authenticationManager.authenticate(any())).thenReturn(authentication);
            when(jwtService.generateToken(user)).thenReturn("token");
            when(refreshTokenService.issue(user)).thenReturn("refresh-token");

            mockMvc.perform(post("/v1/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(LOGIN_JSON))
                    .andExpect(status().isOk())
                    .andExpect(header().string(HttpHeaders.SET_COOKIE, allOf(
                            containsString("refresh_token=refresh-token"),
                            containsString("HttpOnly"),
                            containsString("Path=/v1/auth"),
                            containsString("SameSite=Lax"),
                            containsString("Max-Age=604800")
                    )))
                    .andExpect(jsonPath("$.token").value("token"))
                    .andExpect(jsonPath("$.refreshToken").doesNotExist())
                    .andExpect(jsonPath("$.user.id").value(1))
                    .andExpect(jsonPath("$.user.username").value("john"))
                    .andExpect(jsonPath("$.user.email").value("john@example.com"))
                    .andExpect(jsonPath("$.user.role").value("USER"))
                    .andExpect(jsonPath("$.user.status").value("ACTIVE"));

            var captor = ArgumentCaptor.forClass(UsernamePasswordAuthenticationToken.class);
            verify(authenticationManager).authenticate(captor.capture());
            assertThat(captor.getValue().getName()).isEqualTo("john@example.com");
        }

        @Test
        @DisplayName("should return 401 when credentials are invalid")
        void shouldReturn401WhenCredentialsInvalid() throws Exception {
            when(authenticationManager.authenticate(any()))
                    .thenThrow(new BadCredentialsException("Invalid credentials"));

            mockMvc.perform(post("/v1/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(LOGIN_JSON))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.message").value("Invalid credentials"));
        }

        @Test
        @DisplayName("should return 400 when the email is invalid")
        void shouldReturn400WhenEmailInvalid() throws Exception {
            mockMvc.perform(post("/v1/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"email":"not-an-email","password":"password123"}
                                    """))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors[0].field").value("email"));
        }
    }

    @Nested
    @DisplayName("register")
    class Register {

        @Test
        @DisplayName("should delegate registration to the AuthService")
        void shouldDelegateRegistration() throws Exception {
            mockMvc.perform(post("/v1/auth/register")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(REGISTER_JSON))
                    .andExpect(status().isOk());

            verify(authService).register(any(RegisterRequest.class));
        }

        @Test
        @DisplayName("should return 409 when the email is already registered")
        void shouldReturn409WhenEmailAlreadyRegistered() throws Exception {
            doThrow(new EmailAlreadyRegisteredException("Email already registered"))
                    .when(authService).register(any(RegisterRequest.class));

            mockMvc.perform(post("/v1/auth/register")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(REGISTER_JSON))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.message").value("Email already registered"));
        }
    }

    @Nested
    @DisplayName("refresh")
    class Refresh {

        @Test
        @DisplayName("should rotate refresh cookie and return new access token and user")
        void shouldRotateRefreshToken() throws Exception {
            var user = new User(1L, "john", "john@example.com", "hash", UserRole.USER, UserStatus.ACTIVE);
            when(refreshTokenService.rotate("old-refresh"))
                    .thenReturn(new RefreshTokenService.RotatedTokens(user, "new-refresh"));
            when(jwtService.generateToken(user)).thenReturn("new-access");

            mockMvc.perform(post("/v1/auth/refresh")
                            .cookie(new Cookie("refresh_token", "old-refresh")))
                    .andExpect(status().isOk())
                    .andExpect(header().string(HttpHeaders.SET_COOKIE, allOf(
                            containsString("refresh_token=new-refresh"),
                            containsString("HttpOnly"),
                            containsString("Path=/v1/auth"),
                            containsString("SameSite=Lax"),
                            containsString("Max-Age=604800")
                    )))
                    .andExpect(jsonPath("$.token").value("new-access"))
                    .andExpect(jsonPath("$.refreshToken").doesNotExist())
                    .andExpect(jsonPath("$.user.email").value("john@example.com"));
        }

        @Test
        @DisplayName("should return 401 and clear cookie when refresh token is invalid or revoked")
        void shouldReturn401WhenRefreshTokenInvalid() throws Exception {
            when(refreshTokenService.rotate("bad-refresh"))
                    .thenThrow(new InvalidRefreshTokenException("Invalid or expired refresh token"));

            mockMvc.perform(post("/v1/auth/refresh")
                            .cookie(new Cookie("refresh_token", "bad-refresh")))
                    .andExpect(status().isUnauthorized())
                    .andExpect(header().string(HttpHeaders.SET_COOKIE, allOf(
                            containsString("refresh_token="),
                            containsString("Path=/v1/auth"),
                            containsString("Max-Age=0")
                    )))
                    .andExpect(jsonPath("$.message").value("Invalid or expired refresh token"));
        }

        @Test
        @DisplayName("should return 401 and clear cookie when refresh cookie is missing")
        void shouldReturn401WhenRefreshCookieMissing() throws Exception {
            mockMvc.perform(post("/v1/auth/refresh"))
                    .andExpect(status().isUnauthorized())
                    .andExpect(header().string(HttpHeaders.SET_COOKIE, allOf(
                            containsString("refresh_token="),
                            containsString("Path=/v1/auth"),
                            containsString("Max-Age=0")
                    )))
                    .andExpect(jsonPath("$.message").value("Invalid or expired refresh token"));

            verifyNoInteractions(refreshTokenService);
        }
    }

    @Nested
    @DisplayName("logout")
    class Logout {

        @Test
        @DisplayName("should delegate logout to AuthService, clear refresh cookie, and return 204")
        void shouldLogoutAndReturn204() throws Exception {
            var user = new User(7L, "john", "john@example.com", "hash", UserRole.USER, UserStatus.ACTIVE);
            var principal = new UserDetailsAdapter(user);
            SecurityContextHolder.getContext().setAuthentication(
                    new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities()));

            mockMvc.perform(post("/v1/auth/logout"))
                    .andExpect(status().isNoContent())
                    .andExpect(header().string(HttpHeaders.SET_COOKIE, allOf(
                            containsString("refresh_token="),
                            containsString("HttpOnly"),
                            containsString("Path=/v1/auth"),
                            containsString("Max-Age=0")
                    )));

            verify(authService).logout(7L);
        }
    }

    @Nested
    @DisplayName("me")
    class Me {

        @Test
        @DisplayName("should return currently authenticated user details")
        void shouldReturnCurrentUser() throws Exception {
            var user = new User(7L, "john", "john@example.com", "hash", UserRole.ADMIN, UserStatus.ACTIVE);
            var principal = new UserDetailsAdapter(user);
            SecurityContextHolder.getContext().setAuthentication(
                    new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities()));

            mockMvc.perform(get("/v1/auth/me"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.id").value(7))
                    .andExpect(jsonPath("$.username").value("john"))
                    .andExpect(jsonPath("$.email").value("john@example.com"))
                    .andExpect(jsonPath("$.role").value("ADMIN"))
                    .andExpect(jsonPath("$.status").value("ACTIVE"));
        }
    }

    @Nested
    @DisplayName("versioning")
    class Versioning {

        @Test
        @DisplayName("should reject unsupported version with 400")
        void shouldRejectUnsupportedVersion() throws Exception {
            mockMvc.perform(post("/v9/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(LOGIN_JSON))
                    .andExpect(status().isBadRequest());
        }
    }
}
