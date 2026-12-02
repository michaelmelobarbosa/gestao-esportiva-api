package br.gov.quixada.sports.config;

import br.gov.quixada.sports.security.users.UserAuditExportFormat;
import org.springframework.context.annotation.Configuration;
import org.springframework.format.FormatterRegistry;
import org.springframework.http.server.RequestPath;
import org.springframework.web.accept.ApiVersionParser;
import org.springframework.web.accept.SemanticApiVersionParser;
import org.springframework.web.servlet.config.annotation.ApiVersionConfigurer;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.Locale;
import java.util.function.Predicate;

@Configuration
public class ApiVersioningConfig implements WebMvcConfigurer {

    public static final String CURRENT_VERSION = "1.0";

    private static final String VERSIONED_PATH = "^/v[^/]*(/.*)?$";
    private static final String STRICT_PATH_VERSION = "^v[1-9]\\d*$";
    private static final String STRICT_SEMANTIC_VERSION = "^[1-9]\\d*\\.\\d+$";
    private static final String[] NON_VERSIONED_PREFIXES = {"/v3/api-docs", "/swagger-ui"};
    private static final SemanticApiVersionParser DELEGATE_PARSER = new SemanticApiVersionParser();

    @Override
    public void configureApiVersioning(ApiVersionConfigurer configurer) {
        configurer.usePathSegment(0, versionedPath())
                .setVersionParser(versionParser())
                .setVersionRequired(false)
                .addSupportedVersions(CURRENT_VERSION);
    }

    @Override
    public void addFormatters(FormatterRegistry registry) {
        registry.addConverter(String.class, UserAuditExportFormat.class,
                raw -> UserAuditExportFormat.valueOf(raw.trim().toUpperCase(Locale.ROOT)));
    }

    public static ApiVersionParser<SemanticApiVersionParser.Version> versionParser() {
        return raw -> {
            if (raw == null || (!raw.matches(STRICT_PATH_VERSION) && !raw.matches(STRICT_SEMANTIC_VERSION))) {
                throw new IllegalArgumentException("Invalid API version: " + raw);
            }
            return DELEGATE_PARSER.parseVersion(raw);
        };
    }

    public static Predicate<RequestPath> versionedPath() {
        return path -> {
            var value = path.pathWithinApplication().value();
            for (var prefix : NON_VERSIONED_PREFIXES) {
                if (value.equals(prefix) || value.startsWith(prefix + "/")) {
                    return false;
                }
            }
            return value.matches(VERSIONED_PATH);
        };
    }
}
