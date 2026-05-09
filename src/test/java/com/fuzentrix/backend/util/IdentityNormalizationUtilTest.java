package com.fuzentrix.backend.util;

import com.fuzentrix.backend.exception.BadRequestException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class IdentityNormalizationUtilTest {

    @Test
    void normalizeEmailTrimsAndLowerCases() {
        assertEquals("student@example.com", IdentityNormalizationUtil.normalizeEmail("  Student@Example.com "));
    }

    @Test
    void normalizeIndianMobileAcceptsSupportedFormats() {
        assertEquals("+919876543210", IdentityNormalizationUtil.normalizeIndianMobile("9876543210"));
        assertEquals("+919876543210", IdentityNormalizationUtil.normalizeIndianMobile("09876543210"));
        assertEquals("+919876543210", IdentityNormalizationUtil.normalizeIndianMobile("919876543210"));
        assertEquals("+919876543210", IdentityNormalizationUtil.normalizeIndianMobile("+919876543210"));
    }

    @Test
    void normalizeIndianMobileRejectsInvalidFormat() {
        assertThrows(BadRequestException.class, () -> IdentityNormalizationUtil.normalizeIndianMobile("12345"));
    }
}
