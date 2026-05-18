package com.fuzentrix.backend.dto.request.admin;

import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class AdminProgressResetRequest {

    @NotNull(message = "confirm must be true to reset all progress")
    private Boolean confirm;

    private String reason;
}
