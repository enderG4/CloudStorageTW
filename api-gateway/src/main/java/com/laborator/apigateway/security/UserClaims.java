package com.laborator.apigateway.security;

import java.util.UUID;

public record UserClaims(
        UUID userId,
        String email,
        String username,
        String name,
        String role
) {
}
