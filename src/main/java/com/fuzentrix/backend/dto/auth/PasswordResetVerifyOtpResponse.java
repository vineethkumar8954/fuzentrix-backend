package com.fuzentrix.backend.dto.auth;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class PasswordResetVerifyOtpResponse {
    private String resetToken;
    private long expiresInSeconds;
}
