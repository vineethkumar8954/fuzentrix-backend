package com.fuzentrix.backend.dto.request.student;

import com.fuzentrix.backend.enums.PlayerEvent;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@NoArgsConstructor
public class VideoProgressRequest {

    @NotNull
    @Min(0)
    private Integer positionSeconds;

    @Min(0)
    private Integer deltaSeconds;   // seconds elapsed since last heartbeat — null for PLAY/SEEK

    @NotNull
    private PlayerEvent playerEvent;
}
