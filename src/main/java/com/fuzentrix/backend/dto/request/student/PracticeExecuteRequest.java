package com.fuzentrix.backend.dto.request.student;

import jakarta.validation.constraints.NotBlank;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class PracticeExecuteRequest {

    @NotBlank
    private String language;

    @NotBlank
    private String sourceCode;

    private String stdin;
}
