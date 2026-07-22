package com.fuzentrix.backend.dto.request.admin;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class AdminSetPermissionOverrideRequest {

    // null = remove override, true = grant, false = deny
    @JsonProperty("isGranted")
    private Boolean isGranted;
}
