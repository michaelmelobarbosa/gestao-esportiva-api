package br.gov.quixada.sports.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.function.Predicate;

import br.gov.quixada.sports.security.users.UserAuditExportFormat;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.format.support.DefaultFormattingConversionService;
import org.springframework.http.server.RequestPath;
import org.springframework.web.servlet.config.annotation.ApiVersionConfigurer;

@ExtendWith(MockitoExtension.class)
@DisplayName("ApiVersioningConfig")
class ApiVersioningConfigTest {

    @Mock
    private ApiVersionConfigurer configurer;

    @Test
    @DisplayName("should configure strict path-segment versioning without a default version")
    void shouldConfigurePathSegmentVersioning() {
        when(configurer.usePathSegment(eq(0), any())).thenReturn(configurer);
        when(configurer.setVersionParser(any())).thenReturn(configurer);
        when(configurer.setVersionRequired(anyBoolean())).thenReturn(configurer);
        when(configurer.addSupportedVersions(any(String[].class))).thenReturn(configurer);

        new ApiVersioningConfig().configureApiVersioning(configurer);

        var predicateCaptor = ArgumentCaptor.forClass(Predicate.class);
        verify(configurer).usePathSegment(eq(0), predicateCaptor.capture());
        verify(configurer).setVersionParser(any());
        verify(configurer).setVersionRequired(false);
        verify(configurer).addSupportedVersions(ApiVersioningConfig.CURRENT_VERSION);
        verify(configurer, never()).setDefaultVersion(anyString());

        @SuppressWarnings("unchecked")
        Predicate<RequestPath> versionedPath = predicateCaptor.getValue();

        assertThat(versionedPath.test(RequestPath.parse("/v1/athletes", ""))).isTrue();
        assertThat(versionedPath.test(RequestPath.parse("/v10/clubs", ""))).isTrue();
        assertThat(versionedPath.test(RequestPath.parse("/v01/athletes", ""))).isTrue();
        assertThat(versionedPath.test(RequestPath.parse("/v1.0/athletes", ""))).isTrue();
        assertThat(versionedPath.test(RequestPath.parse("/vx/athletes", ""))).isTrue();
        assertThat(versionedPath.test(RequestPath.parse("/error", ""))).isFalse();
        assertThat(versionedPath.test(RequestPath.parse("/auth/login", ""))).isFalse();
        assertThat(versionedPath.test(RequestPath.parse("/v3/api-docs", ""))).isFalse();
        assertThat(versionedPath.test(RequestPath.parse("/v3/api-docs/swagger-config", ""))).isFalse();
        assertThat(versionedPath.test(RequestPath.parse("/swagger-ui/index.html", ""))).isFalse();
    }

    @Test
    @DisplayName("should parse canonical versions and reject malformed or zero-padded path versions")
    void shouldValidateVersionFormatStrictly() {
        var parser = ApiVersioningConfig.versionParser();

        assertThat(parser.parseVersion("v1").toString()).isEqualTo("1.0.0");
        assertThat(parser.parseVersion("v10").toString()).isEqualTo("10.0.0");
        assertThat(parser.parseVersion("1.0").toString()).isEqualTo("1.0.0");

        assertThatThrownBy(() -> parser.parseVersion("v01")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> parser.parseVersion("v1.0")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> parser.parseVersion("vx")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> parser.parseVersion("v0")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> parser.parseVersion("v")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("should register case-insensitive converter for UserAuditExportFormat")
    void shouldConvertLowercaseAuditExportFormat() {
        var registry = new DefaultFormattingConversionService();
        new ApiVersioningConfig().addFormatters(registry);

        assertThat(registry.convert("csv", UserAuditExportFormat.class)).isEqualTo(UserAuditExportFormat.CSV);
        assertThat(registry.convert("json", UserAuditExportFormat.class)).isEqualTo(UserAuditExportFormat.JSON);
    }
}
