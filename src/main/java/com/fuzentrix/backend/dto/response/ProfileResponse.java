package com.fuzentrix.backend.dto.response;

import lombok.Builder;
import lombok.Getter;
import lombok.Setter;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@Getter
@Setter
@Builder
public class ProfileResponse {

    private UUID userId;
    private String publicUserId;
    private String email;
    private String role;
    private List<String> roles;
    private List<String> permissions;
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
    private String dateOfBirth;
    private String gender;
    private String location;
    private String linkedinUrl;
    private String studentId;
    private String graduationYear;
    private String experience;
    private Map<String, Object> extendedData;
    private Boolean impersonationActive;
    private UUID impersonationActorUserId;
    private String impersonationActorEmail;
    private List<String> impersonationActorPermissions;
    private String impersonationPurpose;
    private String impersonationTargetRole;
    private String impersonationStartedAt;
}
