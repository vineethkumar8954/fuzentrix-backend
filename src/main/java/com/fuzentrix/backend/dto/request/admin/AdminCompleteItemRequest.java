package com.fuzentrix.backend.dto.request.admin;

import jakarta.validation.constraints.NotBlank;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class AdminCompleteItemRequest {

    @NotBlank
    private String reason;
}
