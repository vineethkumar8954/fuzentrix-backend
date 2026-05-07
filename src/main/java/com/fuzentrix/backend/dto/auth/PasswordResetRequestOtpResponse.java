package com.fuzentrix.backend.dto.auth;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class PasswordResetRequestOtpResponse {
    private String email;
    private String maskedEmail;
    private long resendCooldownSeconds;
    private long otpExpiresInSeconds;
}
