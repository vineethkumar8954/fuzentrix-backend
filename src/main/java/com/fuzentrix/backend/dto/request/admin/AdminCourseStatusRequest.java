package com.fuzentrix.backend.dto.request.admin;

import jakarta.validation.constraints.NotBlank;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class AdminCourseStatusRequest {

    @NotBlank
    private String action; // "PUBLISH", "UNPUBLISH"

    private String reason; // optional for UNPUBLISH (recorded in audit log)
}
