package com.fuzentrix.backend.service.signup;

import java.time.OffsetDateTime;

public record OtpChallengeState(
        String email,
        String mobileNumber,
        String otpHash,
        OffsetDateTime createdAt,
        OffsetDateTime expiresAt,
        OffsetDateTime lastSentAt
) {
}
