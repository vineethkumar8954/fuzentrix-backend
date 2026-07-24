package com.fuzentrix.backend.service;

public record RefreshTokenPair(
        String accessToken,
        String refreshToken
) {
}
