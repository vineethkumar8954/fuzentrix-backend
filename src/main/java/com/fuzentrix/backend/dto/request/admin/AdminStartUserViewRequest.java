package com.fuzentrix.backend.dto.request.admin;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class AdminStartUserViewRequest {

    @NotBlank
    @Size(max = 500)
    private String purpose;
}
