package com.fuzentrix.backend.dto.response.student;

import com.fuzentrix.backend.enums.QuizSubmissionMode;
import lombok.Builder;
import lombok.Getter;
import lombok.Setter;

import java.time.OffsetDateTime;
import java.util.List;

@Getter
@Setter
@Builder
public class AttemptStateResponse {
    private Long attemptId;
    private int attemptNumber;
    private boolean isSubmitted;
    private boolean isRevealed;
    private QuizSubmissionMode submissionMode;
    private OffsetDateTime startedAt;
    private OffsetDateTime submittedAt;
    private Integer scorePercentage;
    private Boolean isPassing;
    private List<QuestionResult> results;
}
