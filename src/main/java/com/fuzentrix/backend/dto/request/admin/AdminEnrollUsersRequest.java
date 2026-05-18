package com.fuzentrix.backend.dto.request.admin;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

import java.util.List;
import java.util.UUID;

@Getter
@Setter
public class AdminEnrollUsersRequest {

    @NotNull
    private UUID courseId;

    @NotEmpty
    @Size(max = 100, message = "Cannot enroll more than 100 users at once")
    private List<@NotNull UUID> userIds;
}
