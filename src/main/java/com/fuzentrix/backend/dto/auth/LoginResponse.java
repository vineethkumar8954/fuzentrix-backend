package com.fuzentrix.backend.dto.auth;

import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class LoginResponse {

    private final boolean twoFactorRequired;
    private final String challengeToken;
    private final String maskedEmail;
    private final long resendCooldownSeconds;
    private final long otpExpirySeconds;
}
