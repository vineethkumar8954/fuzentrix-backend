package com.fuzentrix.backend.service.signup;

import java.time.OffsetDateTime;

public record VerifiedSignupState(
        String email,
        String mobileNumber,
        OffsetDateTime verifiedAt
) {
}
