package br.gov.quixada.sports.security.users;

import br.gov.quixada.sports.security.auth.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * Blocks production startup when the V11/V17 seeded SUPERADMIN still uses the
 * publicly committed default password.
 */
@Component
@Profile("prod & !superadmin-reset")
@RequiredArgsConstructor
public class ProdSuperadminPasswordGuard implements ApplicationRunner {

    static final String SEED_SUPERADMIN_EMAIL = "admin@quixada.gov.br";
    static final String SEED_SUPERADMIN_PASSWORD = "admin@123";

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    @Override
    public void run(ApplicationArguments args) {
        verifySeedPasswordRotated();
    }

    void verifySeedPasswordRotated() {
        userRepository.findByEmail(SEED_SUPERADMIN_EMAIL)
                .ifPresent(user -> {
                    if (user.getPassword() != null
                            && passwordEncoder.matches(SEED_SUPERADMIN_PASSWORD, user.getPassword())) {
                        throw new IllegalStateException(
                                "Default seed password for SUPERADMIN '" + SEED_SUPERADMIN_EMAIL
                                        + "' must be rotated before starting in production. "
                                        + "Run the recovery CLI with '--spring.profiles.active=prod,superadmin-reset' "
                                        + "(see docs/operacao/superadmin-recovery.md).");
                    }
                });
    }
}
