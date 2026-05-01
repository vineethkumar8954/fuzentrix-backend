package com.fuzentrix.backend.dto.request;

import com.fuzentrix.backend.enums.StatusAction;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Schema(description = "Request body for performing a course status transition")
public class StatusActionRequest {

    @NotNull(message = "action is required")
    @Schema(description = "Status transition action to perform",
            example = "SUBMIT_FOR_REVIEW",
            allowableValues = {"SUBMIT_FOR_REVIEW", "APPROVE", "REQUEST_REVISION", "UNPUBLISH"},
            requiredMode = Schema.RequiredMode.REQUIRED)
    private StatusAction action;
}
