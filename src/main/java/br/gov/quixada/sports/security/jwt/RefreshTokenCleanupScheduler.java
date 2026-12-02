package br.gov.quixada.sports.security.jwt;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class RefreshTokenCleanupScheduler {

    private final RefreshTokenService refreshTokenService;

    @Scheduled(cron = "${api.security.token.purge-cron:0 30 3 * * *}", zone = "America/Fortaleza")
    public void purgeExpiredTokens() {
        int removed = refreshTokenService.purgeExpiredAndOldRevoked();
        if (removed > 0) {
            log.info("Purged {} expired or old revoked refresh tokens", removed);
        }
    }
}