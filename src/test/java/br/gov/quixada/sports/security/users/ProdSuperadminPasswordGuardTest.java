package br.gov.quixada.sports.security.users;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;

import br.gov.quixada.sports.security.auth.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;

@ExtendWith(MockitoExtension.class)
@DisplayName("ProdSuperadminPasswordGuard")
class ProdSuperadminPasswordGuardTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    private ProdSuperadminPasswordGuard guard;

    @BeforeEach
    void setUp() {
        guard = new ProdSuperadminPasswordGuard(userRepository, passwordEncoder);
    }

    private User seedUser(String encodedPassword) {
        return new User("admin", ProdSuperadminPasswordGuard.SEED_SUPERADMIN_EMAIL,
                encodedPassword, UserRole.SUPERADMIN);
    }

    @Test
    @DisplayName("should fail startup in prod when seed SUPERADMIN still has the default password")
    void shouldFailStartupWhenSeedPasswordUnrotated() {
        var superadmin = seedUser("$2a$10$seedHash");
        when(userRepository.findByEmail(ProdSuperadminPasswordGuard.SEED_SUPERADMIN_EMAIL))
                .thenReturn(Optional.of(superadmin));
        when(passwordEncoder.matches(ProdSuperadminPasswordGuard.SEED_SUPERADMIN_PASSWORD, "$2a$10$seedHash"))
                .thenReturn(true);

        assertThatThrownBy(() -> guard.run(new DefaultApplicationArguments()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("superadmin-reset")
                .hasMessageContaining("docs/operacao/superadmin-recovery.md");
    }

    @Test
    @DisplayName("should allow startup when seed SUPERADMIN password has been rotated")
    void shouldAllowStartupWhenSeedPasswordRotated() {
        var superadmin = seedUser("$2a$10$rotatedHash");
        when(userRepository.findByEmail(ProdSuperadminPasswordGuard.SEED_SUPERADMIN_EMAIL))
                .thenReturn(Optional.of(superadmin));
        when(passwordEncoder.matches(ProdSuperadminPasswordGuard.SEED_SUPERADMIN_PASSWORD, "$2a$10$rotatedHash"))
                .thenReturn(false);

        assertThatCode(() -> guard.run(new DefaultApplicationArguments()))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("should allow startup when seed SUPERADMIN email is not present")
    void shouldAllowStartupWhenSeedUserMissing() {
        when(userRepository.findByEmail(ProdSuperadminPasswordGuard.SEED_SUPERADMIN_EMAIL))
                .thenReturn(Optional.empty());

        assertThatCode(() -> guard.run(new DefaultApplicationArguments()))
                .doesNotThrowAnyException();

        verify(passwordEncoder, never()).matches(anyString(), anyString());
    }

    @Test
    @DisplayName("should activate only under prod profile and exclude superadmin-reset")
    void shouldTargetProdExcludingSuperadminReset() {
        Profile profile = ProdSuperadminPasswordGuard.class.getAnnotation(Profile.class);

        assertThat(profile).isNotNull();
        assertThat(profile.value()).containsExactly("prod & !superadmin-reset");
    }
}
