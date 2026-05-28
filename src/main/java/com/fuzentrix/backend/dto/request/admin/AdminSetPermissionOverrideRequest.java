package com.fuzentrix.backend.dto.request.admin;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class AdminSetPermissionOverrideRequest {

    // null = remove override, true = grant, false = deny
    private Boolean isGranted;
}
