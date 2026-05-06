package com.fuzentrix.backend.util;

public final class LogMaskingUtil {

    private LogMaskingUtil() {
    }

    public static String maskEmail(String email) {
        if (email == null || email.isBlank()) {
            return "***";
        }

        int atIndex = email.indexOf('@');
        if (atIndex <= 2) {
            return "***" + email.substring(Math.max(0, atIndex));
        }
        return email.substring(0, 2) + "****" + email.substring(atIndex);
    }

    public static String maskMobile(String mobileNumber) {
        if (mobileNumber == null || mobileNumber.isBlank()) {
            return "****";
        }
        if (mobileNumber.length() < 4) {
            return "****";
        }
        return "******" + mobileNumber.substring(mobileNumber.length() - 4);
    }
}
