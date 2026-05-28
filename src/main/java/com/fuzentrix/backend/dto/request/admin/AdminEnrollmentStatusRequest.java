package com.fuzentrix.backend.dto.request.admin;

import jakarta.validation.constraints.NotBlank;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class AdminEnrollmentStatusRequest {

    @NotBlank
    private String status;

    private String reason;
}
