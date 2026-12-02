package br.gov.quixada.sports.security.users;

import jakarta.persistence.*;
import lombok.*;

@Entity
@Getter
@Setter
@Table(name = "db_users", uniqueConstraints = @UniqueConstraint(name = "uk_db_users_email", columnNames = "email"))
@AllArgsConstructor
@NoArgsConstructor
@EqualsAndHashCode(of = "id")
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, length = 20)
    private String username;
    @Column(nullable = false, length = 254)
    private String email;
    @Column(nullable = false, length = 255)
    private String password;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private UserRole role;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private UserStatus status = UserStatus.ACTIVE;
    @Column(nullable = false)
    private int tokenVersion = 0;
    @Version
    @Column(nullable = false)
    private long version = 0L;

    public User(String username, String email, String password, UserRole role) {
        this.username = username;
        this.email = email;
        this.password = password;
        this.role = role;
    }

    public User(Long id, String username, String email, String password, UserRole role, UserStatus status) {
        this.id = id;
        this.username = username;
        this.email = email;
        this.password = password;
        this.role = role;
        this.status = status;
        this.tokenVersion = 0;
        this.version = 0L;
    }

    public void incrementTokenVersion() {
        this.tokenVersion++;
    }

    @PrePersist
    private void prePersist() {
        if (this.status == null) {
            this.status = UserStatus.ACTIVE;
        }
    }
}
