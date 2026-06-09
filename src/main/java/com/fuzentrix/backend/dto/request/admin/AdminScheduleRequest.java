package com.fuzentrix.backend.dto.request.admin;

import lombok.Getter;
import lombok.Setter;

import java.time.OffsetDateTime;

@Getter
@Setter
public class AdminScheduleRequest {

    private OffsetDateTime availableAt;
}
