package br.gov.quixada.sports.security.users;

import jakarta.persistence.criteria.Predicate;
import org.springframework.data.jpa.domain.Specification;

import java.util.ArrayList;
import java.util.Locale;

public final class UserSpecifications {

    private UserSpecifications() {
    }

    public static Specification<User> withFilters(String search, UserStatus status) {
        return (root, query, builder) -> {
            var predicates = new ArrayList<Predicate>();

            if (search != null && !search.isBlank()) {
                var pattern = "%" + escapeLike(search.toLowerCase(Locale.ROOT)) + "%";
                predicates.add(builder.or(
                        builder.like(builder.lower(root.<String>get("username")), pattern, '\\'),
                        builder.like(builder.lower(root.<String>get("email")), pattern, '\\')));
            }

            if (status != null) {
                predicates.add(builder.equal(root.get("status"), status));
            }

            return builder.and(predicates.toArray(new Predicate[0]));
        };
    }

    private static String escapeLike(String value) {
        return value.replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
    }
}
