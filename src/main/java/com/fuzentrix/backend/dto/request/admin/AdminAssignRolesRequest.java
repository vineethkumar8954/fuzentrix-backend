package com.fuzentrix.backend.dto.request.admin;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import lombok.Getter;
import lombok.Setter;

import java.util.List;

@Getter
@Setter
public class AdminAssignRolesRequest {

    @NotEmpty
    private List<@NotBlank String> roleNames;
}
