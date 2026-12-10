package br.gov.quixada.sports.security.auth;

import br.gov.quixada.sports.security.auth.exception.InvalidRefreshTokenException;
import br.gov.quixada.sports.security.auth.exception.TooManyAttemptsException;
import br.gov.quixada.sports.security.jwt.JwtService;
import br.gov.quixada.sports.security.jwt.RefreshTokenService;
import br.gov.quixada.sports.security.users.UserDetailsAdapter;
import br.gov.quixada.sports.security.users.UserMapper;
import br.gov.quixada.sports.security.users.dto.LoginRequest;
import br.gov.quixada.sports.security.users.dto.LoginResponse;
import br.gov.quixada.sports.security.users.dto.RegisterRequest;
import br.gov.quixada.sports.security.users.dto.UserResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;
import java.util.Objects;

@RestController
@RequestMapping(path = "/v{version}/auth", version = "1.0")
@RequiredArgsConstructor
@Tag(name = "Authentication", description = "Registration, login, token refresh, and logout")
public class AuthController {

    private static final String INVALID_REFRESH_TOKEN_MSG = "Invalid or expired refresh token";

    private final AuthService authService;
    private final AuthenticationManager authenticationManager;
    private final JwtService jwtService;
    private final RefreshTokenService refreshTokenService;
    private final RefreshTokenCookieService refreshTokenCookieService;
    private final UserMapper userMapper;
    private final LoginRateLimiter loginRateLimiter;

    @Operation(summary = "Authenticate user, return JWT access token, and set HttpOnly refresh cookie")
    @SecurityRequirements
    @PostMapping("/login")
    public ResponseEntity<LoginResponse> login(@RequestBody @Valid LoginRequest request,
                                               HttpServletRequest httpRequest) {
        var ip = httpRequest.getRemoteAddr();

        var waitTime = loginRateLimiter.attempt(ip, request.email());
        if (waitTime.isPresent()) {
            throw new TooManyAttemptsException(toSeconds(waitTime.get()));
        }

        var usernamePassword = new UsernamePasswordAuthenticationToken(request.email(), request.password());
        var auth = authenticationManager.authenticate(usernamePassword);
        loginRateLimiter.returnAttempt(ip, request.email());

        var userDetails = (UserDetailsAdapter) Objects.requireNonNull(auth.getPrincipal());
        var user = userDetails.user();
        var token = jwtService.generateToken(user);
        var refreshToken = refreshTokenService.issue(user);
        var cookie = refreshTokenCookieService.buildRefreshCookie(refreshToken);

        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, cookie.toString())
                .body(new LoginResponse(token, userMapper.toResponse(user)));
    }

    @Operation(summary = "Rotate HttpOnly refresh cookie and return a new JWT access token")
    @SecurityRequirements
    @PostMapping("/refresh")
    public ResponseEntity<LoginResponse> refresh(HttpServletRequest httpRequest,
                                                 HttpServletResponse httpResponse) {
        var waitTime = loginRateLimiter.attemptRefresh(httpRequest.getRemoteAddr());
        if (waitTime.isPresent()) {
            throw new TooManyAttemptsException(toSeconds(waitTime.get()));
        }

        var rawToken = refreshTokenCookieService.extractRefreshToken(httpRequest).orElse(null);
        if (rawToken == null) {
            httpResponse.addHeader(HttpHeaders.SET_COOKIE,
                    refreshTokenCookieService.buildClearRefreshCookie().toString());
            throw new InvalidRefreshTokenException(INVALID_REFRESH_TOKEN_MSG);
        }

        try {
            var rotated = refreshTokenService.rotate(rawToken);
            var accessToken = jwtService.generateToken(rotated.user());
            var cookie = refreshTokenCookieService.buildRefreshCookie(rotated.refreshToken());
            return ResponseEntity.ok()
                    .header(HttpHeaders.SET_COOKIE, cookie.toString())
                    .body(new LoginResponse(accessToken, userMapper.toResponse(rotated.user())));
        } catch (InvalidRefreshTokenException ex) {
            httpResponse.addHeader(HttpHeaders.SET_COOKIE,
                    refreshTokenCookieService.buildClearRefreshCookie().toString());
            throw ex;
        }
    }

    @Operation(summary = "Logout user, revoke refresh tokens, and clear HttpOnly refresh cookie")
    @PostMapping("/logout")
    public ResponseEntity<Void> logout(@AuthenticationPrincipal UserDetailsAdapter principal) {
        authService.logout(principal.user().getId());
        var clearCookie = refreshTokenCookieService.buildClearRefreshCookie();
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, clearCookie.toString())
                .build();
    }

    @Operation(summary = "Return the currently authenticated user")
    @GetMapping("/me")
    public ResponseEntity<UserResponse> me(@AuthenticationPrincipal UserDetailsAdapter principal) {
        return ResponseEntity.ok(userMapper.toResponse(principal.user()));
    }

    @Operation(summary = "Register a new user")
    @SecurityRequirements
    @PostMapping("/register")
    public ResponseEntity<Void> register(@RequestBody @Valid RegisterRequest request,
                                         HttpServletRequest httpRequest) {
        var waitTime = loginRateLimiter.attemptRegister(httpRequest.getRemoteAddr());
        if (waitTime.isPresent()) {
            throw new TooManyAttemptsException(toSeconds(waitTime.get()));
        }
        authService.register(request);
        return ResponseEntity.ok().build();
    }

    private static long toSeconds(Duration waitTime) {
        return Math.max(1L, (long) Math.ceil(waitTime.toNanos() / 1_000_000_000.0));
    }
}
