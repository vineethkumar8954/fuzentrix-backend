package com.fuzentrix.backend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

public class AuthDto {

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class LoginRequest {
        // @Pattern covers format validation; @Email is redundant and removed.
        @NotBlank(message = "Email is required")
        @Pattern(
                regexp = "^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,6}$",
                message = "Email must be a valid and properly formatted address"
        )
        private String email;

        @NotBlank(message = "Password is required")
        private String password;

        private String deviceInfo;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class RegisterRequest {
        @NotBlank(message = "Full Name is required")
        @Size(max = 255, message = "Full Name cannot exceed 255 characters")
        private String fullName;

        // @Pattern covers format validation; @Email is redundant and removed.
        @NotBlank(message = "Email is required")
        @Pattern(
                regexp = "^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,6}$",
                message = "Email must be a valid and properly formatted address"
        )
        private String email;

        @NotBlank(message = "Password is required")
        @Size(min = 8, max = 64, message = "Password must be between 8 and 64 characters long")
        @Pattern(
                regexp = "^(?=.*[0-9])(?=.*[a-z])(?=.*[A-Z])(?=.*[@#$%^&+=!_\\-]).*$",
                message = "Password must contain at least one digit, one lowercase, one uppercase, and one special character (@#$%^&+=!_-)"
        )
        private String password;

        @Pattern(
            regexp = "^(?:\\+91|91|0)?[6-9]\\d{9}$",
            message = "Mobile number must be a valid 10-digit Indian number, optionally prefixed with +91"
        )
        private String mobileNumber;

        @Size(max = 255, message = "College name too long")
        private String college;

        @Size(max = 100, message = "Degree too long")
        private String degree;

        @Size(max = 100, message = "Branch too long")
        private String branch;

        @Size(max = 50, message = "Semester/Year too long")
        private String semesterOrYear;

        @Size(max = 255, message = "Organization name too long")
        private String organization;

        @Size(max = 100, message = "Designation too long")
        private String designation;

        @Size(max = 255, message = "Expertise area too long")
        private String expertiseArea;

    }
}
