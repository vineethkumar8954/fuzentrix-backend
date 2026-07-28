package com.fuzentrix.backend.dto.request.student;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@NoArgsConstructor
public class SavePlaygroundRequest {

    @NotBlank(message = "Playground name must not be blank")
    private String name;

    @NotNull(message = "Code must not be null")
    private String code;
}
