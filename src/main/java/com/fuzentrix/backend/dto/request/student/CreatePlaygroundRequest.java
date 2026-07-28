package com.fuzentrix.backend.dto.request.student;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@NoArgsConstructor
public class CreatePlaygroundRequest {

    @NotBlank(message = "Playground name must not be blank")
    private String name;

    @NotNull(message = "Language ID must not be null")
    private Long languageId;
}
