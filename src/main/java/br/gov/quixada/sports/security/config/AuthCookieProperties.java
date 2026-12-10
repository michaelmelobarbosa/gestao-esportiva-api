package br.gov.quixada.sports.security.config;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "api.security.cookie")
public record AuthCookieProperties(
        @NotBlank String name,
        @NotBlank String path,
        @NotBlank @Pattern(regexp = "Strict|Lax|None", message = "sameSite must be Strict, Lax, or None") String sameSite,
        boolean secure,
        String domain
) {

    @AssertTrue(message = "Cookie with SameSite=None requires secure=true")
    public boolean isSameSiteSecureValid() {
        return !"None".equalsIgnoreCase(sameSite) || secure;
    }
}
