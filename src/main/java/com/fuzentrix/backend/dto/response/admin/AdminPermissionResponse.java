package com.fuzentrix.backend.dto.response.admin;

import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class AdminPermissionResponse {

    private final Long id;
    private final String name;
}
