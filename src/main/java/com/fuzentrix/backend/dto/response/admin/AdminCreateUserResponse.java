package com.fuzentrix.backend.dto.response.admin;

import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class AdminCreateUserResponse {

    private final AdminUserDetailResponse user;
    private final String temporaryPassword; // null unless SUPER_ADMIN requested it
}
