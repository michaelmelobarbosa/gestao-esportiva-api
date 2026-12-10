package br.gov.quixada.sports.security.auth;

import br.gov.quixada.sports.security.config.AuthCookieProperties;
import br.gov.quixada.sports.security.jwt.TokenProperties;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("RefreshTokenCookieService & AuthCookieProperties")
class RefreshTokenCookieServiceTest {

    private static final TokenProperties TOKEN_PROPERTIES = new TokenProperties(
            "segredo-de-teste-nao-usar-em-producao",
            "sports-management-api",
            Duration.ofMinutes(15),
            Duration.ofDays(7)
    );

    @Test
    @DisplayName("should build HttpOnly refresh cookie without domain when blank")
    void shouldBuildRefreshCookieWithoutDomain() {
        var props = new AuthCookieProperties("refresh_token", "/v1/auth", "Lax", false, "   ");
        var service = new RefreshTokenCookieService(props, TOKEN_PROPERTIES);

        var cookie = service.buildRefreshCookie("raw-secret");

        assertThat(cookie.getName()).isEqualTo("refresh_token");
        assertThat(cookie.getValue()).isEqualTo("raw-secret");
        assertThat(cookie.isHttpOnly()).isTrue();
        assertThat(cookie.isSecure()).isFalse();
        assertThat(cookie.getSameSite()).isEqualTo("Lax");
        assertThat(cookie.getPath()).isEqualTo("/v1/auth");
        assertThat(cookie.getDomain()).isNull();
        assertThat(cookie.getMaxAge()).isEqualTo(Duration.ofDays(7));
    }

    @Test
    @DisplayName("should build HttpOnly refresh cookie with trimmed domain and secure flag")
    void shouldBuildRefreshCookieWithDomainAndSecure() {
        var props = new AuthCookieProperties("rt", "/v1/auth", "None", true, " api.quixada.gov.br ");
        var service = new RefreshTokenCookieService(props, TOKEN_PROPERTIES);

        var cookie = service.buildRefreshCookie("raw-secret");

        assertThat(cookie.getName()).isEqualTo("rt");
        assertThat(cookie.isHttpOnly()).isTrue();
        assertThat(cookie.isSecure()).isTrue();
        assertThat(cookie.getSameSite()).isEqualTo("None");
        assertThat(cookie.getDomain()).isEqualTo("api.quixada.gov.br");
        assertThat(cookie.getMaxAge()).isEqualTo(Duration.ofDays(7));
    }

    @Test
    @DisplayName("should build clear cookie with Max-Age=0 and matching attributes")
    void shouldBuildClearCookie() {
        var props = new AuthCookieProperties("refresh_token", "/v1/auth", "Strict", true, "quixada.gov.br");
        var service = new RefreshTokenCookieService(props, TOKEN_PROPERTIES);

        var cookie = service.buildClearRefreshCookie();

        assertThat(cookie.getName()).isEqualTo("refresh_token");
        assertThat(cookie.getValue()).isEmpty();
        assertThat(cookie.isHttpOnly()).isTrue();
        assertThat(cookie.isSecure()).isTrue();
        assertThat(cookie.getSameSite()).isEqualTo("Strict");
        assertThat(cookie.getPath()).isEqualTo("/v1/auth");
        assertThat(cookie.getDomain()).isEqualTo("quixada.gov.br");
        assertThat(cookie.getMaxAge()).isEqualTo(Duration.ZERO);
    }

    @Test
    @DisplayName("should extract refresh token from matching non-blank cookie")
    void shouldExtractRefreshToken() {
        var props = new AuthCookieProperties("refresh_token", "/v1/auth", "Lax", false, "");
        var service = new RefreshTokenCookieService(props, TOKEN_PROPERTIES);

        var request = new MockHttpServletRequest();
        request.setCookies(new Cookie("other", "123"), new Cookie("refresh_token", "token-value"));
        assertThat(service.extractRefreshToken(request)).contains("token-value");

        var blankRequest = new MockHttpServletRequest();
        blankRequest.setCookies(new Cookie("refresh_token", "   "));
        assertThat(service.extractRefreshToken(blankRequest)).isEmpty();

        var missingRequest = new MockHttpServletRequest();
        missingRequest.setCookies(new Cookie("other", "123"));
        assertThat(service.extractRefreshToken(missingRequest)).isEmpty();

        assertThat(service.extractRefreshToken(new MockHttpServletRequest())).isEmpty();
    }

    @Test
    @DisplayName("should enforce secure=true when SameSite=None")
    void shouldValidateSameSiteSecureCombination() {
        assertThat(new AuthCookieProperties("refresh_token", "/v1/auth", "None", false, "").isSameSiteSecureValid())
                .isFalse();
        assertThat(new AuthCookieProperties("refresh_token", "/v1/auth", "None", true, "").isSameSiteSecureValid())
                .isTrue();
        assertThat(new AuthCookieProperties("refresh_token", "/v1/auth", "Lax", false, "").isSameSiteSecureValid())
                .isTrue();
    }
}
