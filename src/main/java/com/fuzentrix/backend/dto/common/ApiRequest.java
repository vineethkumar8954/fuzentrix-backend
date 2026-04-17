package com.fuzentrix.backend.dto.common;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.*;

@Getter
@Setter
public class ApiRequest<T> {
    private String requestToken;   // optional — echoed back in response for client correlation

    @Valid                          // CRITICAL: propagates bean validation into the nested DTO
    @NotNull(message = "inputData must not be null")
    private T inputData;
}
