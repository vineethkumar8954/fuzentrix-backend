package com.fuzentrix.backend.service.passwordreset;

import java.time.OffsetDateTime;

public record PasswordResetChallengeState(
        String email,
        String otpHash,
        OffsetDateTime createdAt,
        OffsetDateTime expiresAt,
        OffsetDateTime lastSentAt
) {
}
