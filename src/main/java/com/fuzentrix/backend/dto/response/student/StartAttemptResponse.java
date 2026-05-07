package com.fuzentrix.backend.dto.response.student;

import lombok.Builder;
import lombok.Getter;
import lombok.Setter;

import java.time.OffsetDateTime;
import java.util.List;

@Getter
@Setter
@Builder
public class StartAttemptResponse {
    private Long attemptId;
    private int attemptNumber;
    private Integer timeLimitSeconds;
    private OffsetDateTime startedAt;
    private OffsetDateTime expiresAt;
    private List<QuestionForAttempt> questions;
}
