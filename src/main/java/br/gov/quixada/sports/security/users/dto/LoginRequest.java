package br.gov.quixada.sports.security.users.dto;

import br.gov.quixada.sports.common.validation.MaxUtf8Bytes;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record LoginRequest(
        @NotBlank
        @Email
        @Size(max = 254)
        String email,

        @NotBlank
        @MaxUtf8Bytes(72)
        String password
) {
}
