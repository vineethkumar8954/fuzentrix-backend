package com.fuzentrix.backend.dto.response.admin;

import lombok.Builder;
import lombok.Getter;

import java.util.List;

@Getter
@Builder
public class AdminRoleDetailResponse {

    private final Long id;
    private final String name;
    private final String description;
    private final List<String> permissions;
}
