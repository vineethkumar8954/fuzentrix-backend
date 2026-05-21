package com.fuzentrix.backend.dto.response.admin;

import lombok.Builder;
import lombok.Getter;

import java.util.List;
import java.util.UUID;

@Getter
@Builder
public class AdminMemberLookupResponse {

    private final UUID userId;
    private final String email;
    private final String fullName;
    private final String mobileNumber;
    private final List<String> roles;
    private final Boolean isActive;
    private final long enrollmentCount;
}
