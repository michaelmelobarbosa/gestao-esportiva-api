package br.gov.quixada.sports.security.users.dto;

public record LoginResponse(String token, UserResponse user) {
}
