package com.fuzentrix.backend.service.passwordreset;

import java.time.OffsetDateTime;

public record VerifiedPasswordResetState(
        String email,
        OffsetDateTime verifiedAt
) {
}
