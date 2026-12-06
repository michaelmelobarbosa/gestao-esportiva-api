package br.gov.quixada.sports.security.auth;

import br.gov.quixada.sports.security.config.AuthCookieProperties;
import br.gov.quixada.sports.security.jwt.TokenProperties;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Optional;

@Component
@RequiredArgsConstructor
public class RefreshTokenCookieService {

    private final AuthCookieProperties cookieProperties;
    private final TokenProperties tokenProperties;

    public ResponseCookie buildRefreshCookie(String rawRefreshToken) {
        return baseCookieBuilder(rawRefreshToken, tokenProperties.refreshExpiration()).build();
    }

    public ResponseCookie buildClearRefreshCookie() {
        return baseCookieBuilder("", Duration.ZERO).build();
    }

    public Optional<String> extractRefreshToken(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return Optional.empty();
        }
        String name = cookieProperties.name();
        for (Cookie cookie : cookies) {
            if (name.equals(cookie.getName())) {
                String value = cookie.getValue();
                if (value != null && !value.isBlank()) {
                    return Optional.of(value);
                }
            }
        }
        return Optional.empty();
    }

    public String cookieName() {
        return cookieProperties.name();
    }

    private ResponseCookie.ResponseCookieBuilder baseCookieBuilder(String value, Duration maxAge) {
        ResponseCookie.ResponseCookieBuilder builder = ResponseCookie.from(cookieProperties.name(), value)
                .httpOnly(true)
                .secure(cookieProperties.secure())
                .sameSite(cookieProperties.sameSite())
                .path(cookieProperties.path())
                .maxAge(maxAge);

        String domain = cookieProperties.domain();
        if (domain != null && !domain.isBlank()) {
            builder.domain(domain.trim());
        }
        return builder;
    }
}
