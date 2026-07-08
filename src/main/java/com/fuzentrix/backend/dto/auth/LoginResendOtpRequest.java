package com.fuzentrix.backend.dto.auth;

import jakarta.validation.constraints.NotBlank;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class LoginResendOtpRequest {

    @NotBlank
    private String challengeToken;
}
