package com.fuzentrix.backend.dto.response.student;

import lombok.Builder;
import lombok.Getter;
import lombok.Setter;

import java.time.OffsetDateTime;

@Getter
@Setter
@Builder
public class QuizAttemptListItemResponse {
    private Long attemptId;
    private int attemptNumber;
    private Integer scorePercentage;
    private Boolean isPassing;
    private OffsetDateTime submittedAt;
    private boolean isRevealed;
}
