package com.fuzentrix.backend.dto.request.admin;

import jakarta.validation.constraints.NotBlank;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class AdminUserStatusRequest {

    @NotBlank
    private String action; // "DEACTIVATE" or "REACTIVATE"

    private String reason; // required for DEACTIVATE, optional for REACTIVATE
}
