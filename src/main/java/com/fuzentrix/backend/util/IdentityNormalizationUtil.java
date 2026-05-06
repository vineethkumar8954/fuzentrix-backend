package com.fuzentrix.backend.util;

import com.fuzentrix.backend.exception.BadRequestException;

import java.util.Locale;

public final class IdentityNormalizationUtil {

    private static final String MOBILE_VALIDATION_MESSAGE =
            "Mobile number must be a valid 10-digit Indian number, optionally prefixed with +91";

    private IdentityNormalizationUtil() {
    }

    public static String normalizeEmail(String email) {
        if (email == null) {
            return null;
        }

        return email.trim().toLowerCase(Locale.ROOT);
    }

    public static String normalizeIndianMobile(String mobileNumber) {
        if (mobileNumber == null) {
            return null;
        }

        String cleaned = mobileNumber.trim().replace(" ", "").replace("-", "");
        if (cleaned.isEmpty()) {
            throw new BadRequestException(MOBILE_VALIDATION_MESSAGE);
        }

        if (cleaned.matches("^\\+91[6-9]\\d{9}$")) {
            return cleaned;
        }
        if (cleaned.matches("^91[6-9]\\d{9}$")) {
            return "+" + cleaned;
        }
        if (cleaned.matches("^0[6-9]\\d{9}$")) {
            return "+91" + cleaned.substring(1);
        }
        if (cleaned.matches("^[6-9]\\d{9}$")) {
            return "+91" + cleaned;
        }

        throw new BadRequestException(MOBILE_VALIDATION_MESSAGE);
    }
}
