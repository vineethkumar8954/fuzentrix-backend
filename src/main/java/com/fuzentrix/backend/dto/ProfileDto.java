package com.fuzentrix.backend.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;
import java.util.UUID;

public class ProfileDto {

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class ProfileResponse {
        private UUID userId;
        private String fullName;
        private String avatarUrl;
        private String headline;
        private String bio;
        private String mobileNumber;
        private String collegeName;
        private String degree;
        private String branch;
        private String semesterOrYear;
        private String organization;
        private String designation;
        private String expertiseArea;
        private Map<String, Object> extendedData;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class PublicProfileResponse {
        private UUID userId;
        private String fullName;
        private String avatarUrl;
        private String headline;
        private String bio;
        private String collegeName;
        private String degree;
        private String branch;
        private String semesterOrYear;
        private String organization;
        private String designation;
        private String expertiseArea;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class UpdateProfileRequest {
        private String fullName;
        private String headline;
        private String bio;
        private String mobileNumber;
        private String collegeName;
        private String degree;
        private String branch;
        private String semesterOrYear;
        private String organization;
        private String designation;
        private String expertiseArea;
        private Map<String, Object> extendedData;
    }
}
