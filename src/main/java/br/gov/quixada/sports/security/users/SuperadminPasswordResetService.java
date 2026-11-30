package br.gov.quixada.sports.security.users;

import br.gov.quixada.sports.security.auth.UserRepository;
import br.gov.quixada.sports.security.jwt.RefreshTokenService;
import br.gov.quixada.sports.security.users.exception.OperationNotAllowedException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.CharBuffer;
import java.nio.charset.StandardCharsets;

@Service
@RequiredArgsConstructor
public class SuperadminPasswordResetService {

    private final UserRepository repository;
    private final PasswordEncoder passwordEncoder;
    private final UserAuditService auditService;
    private final RefreshTokenService refreshTokenService;

    @Transactional
    public void reset(String email, char[] newPassword) {
        if (newPassword == null || newPassword.length < 8 || newPassword.length > 72) {
            throw new IllegalArgumentException("Password must be between 8 and 72 characters");
        }
        String rawPassword = new String(newPassword);
        if (rawPassword.isBlank()) {
            throw new IllegalArgumentException("Password cannot be blank");
        }
        if (StandardCharsets.UTF_8.encode(CharBuffer.wrap(newPassword)).remaining() > 72) {
            throw new IllegalArgumentException("Password must be at most 72 bytes in UTF-8");
        }

        var user = repository.findByEmail(email)
                .filter(candidate -> candidate.getRole() == UserRole.SUPERADMIN)
                .orElseThrow(() -> new OperationNotAllowedException(
                        "SUPERADMIN not found for the informed email"));

        user.setPassword(passwordEncoder.encode(rawPassword));
        user.setStatus(UserStatus.ACTIVE);
        user.incrementTokenVersion();
        repository.saveAndFlush(user);
        refreshTokenService.revokeAllForUser(user);

        auditService.recordSystem(user, UserAuditAction.PASSWORD_RESET,
                "password reset via recovery CLI");
    }
}
