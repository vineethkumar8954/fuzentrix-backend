package com.fuzentrix.backend.dto.common;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class ApiRequest<T> {
    private String requestToken;

    @Valid
    @NotNull(message = "inputData must not be null")
    private T inputData;
}
