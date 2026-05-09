package com.fuzentrix.backend.dto.response;

import lombok.Builder;
import lombok.Getter;
import lombok.Setter;

import java.util.UUID;

@Getter
@Setter
@Builder
public class PublicProfileResponse {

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
