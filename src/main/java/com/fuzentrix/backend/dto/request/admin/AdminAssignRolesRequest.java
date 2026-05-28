package com.fuzentrix.backend.dto.request.admin;

import jakarta.validation.constraints.NotBlank;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class AdminAssignRolesRequest {

    @NotBlank
    private String roleName;
}
