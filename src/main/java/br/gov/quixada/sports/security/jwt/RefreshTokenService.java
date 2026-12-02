package br.gov.quixada.sports.security.jwt;

import br.gov.quixada.sports.security.auth.UserRepository;
import br.gov.quixada.sports.security.auth.exception.InvalidRefreshTokenException;
import br.gov.quixada.sports.security.users.User;
import br.gov.quixada.sports.security.users.UserStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.HexFormat;

@Service
@RequiredArgsConstructor
public class RefreshTokenService {

    private static final int TOKEN_BYTE_LENGTH = 32;
    private static final String INVALID_REFRESH_TOKEN_MSG = "Invalid or expired refresh token";

    private final RefreshTokenRepository repository;
    private final UserRepository userRepository;
    private final TokenProperties properties;
    private final Clock clock;
    private final SecureRandom secureRandom = new SecureRandom();

    public record RotatedTokens(User user, String refreshToken) {
    }

    @Transactional
    public String issue(User user) {
        String rawToken = generateRawToken();
        LocalDateTime now = LocalDateTime.now(clock);
        var refreshToken = RefreshToken.builder()
                .user(user)
                .tokenHash(sha256Hex(rawToken))
                .createdAt(now)
                .expiresAt(now.plus(properties.refreshExpiration()))
                .build();
        repository.save(refreshToken);
        return rawToken;
    }

    @Transactional(noRollbackFor = InvalidRefreshTokenException.class)
    public RotatedTokens rotate(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            throw new InvalidRefreshTokenException(INVALID_REFRESH_TOKEN_MSG);
        }

        var token = repository.findByTokenHashForUpdate(sha256Hex(rawToken))
                .orElseThrow(() -> new InvalidRefreshTokenException(INVALID_REFRESH_TOKEN_MSG));

        LocalDateTime now = LocalDateTime.now(clock);

        if (token.isRevoked()) {
            Long userId = token.getUser().getId();
            userRepository.incrementTokenVersionById(userId);
            repository.revokeAllActiveByUserId(userId, now);
            throw new InvalidRefreshTokenException(INVALID_REFRESH_TOKEN_MSG);
        }

        if (token.isExpired(now)) {
            token.revoke(now);
            repository.save(token);
            throw new InvalidRefreshTokenException(INVALID_REFRESH_TOKEN_MSG);
        }

        if (token.getUser().getStatus() != UserStatus.ACTIVE) {
            token.revoke(now);
            repository.save(token);
            throw new InvalidRefreshTokenException(INVALID_REFRESH_TOKEN_MSG);
        }

        token.revoke(now);
        repository.save(token);
        String newRaw = issue(token.getUser());
        return new RotatedTokens(token.getUser(), newRaw);
    }

    @Transactional
    public void revokeAllForUser(User user) {
        revokeAllForUserId(user.getId());
    }

    @Transactional
    public void revokeAllForUserId(Long userId) {
        repository.revokeAllActiveByUserId(userId, LocalDateTime.now(clock));
    }

    @Transactional
    public int purgeExpiredAndOldRevoked() {
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDateTime revokedCutoff = now.minus(properties.refreshExpiration());
        return repository.purgeExpiredOrRevoked(now, revokedCutoff);
    }

    private String generateRawToken() {
        byte[] bytes = new byte[TOKEN_BYTE_LENGTH];
        secureRandom.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String sha256Hex(String rawToken) {
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(rawToken.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 algorithm not available", e);
        }
    }
}
