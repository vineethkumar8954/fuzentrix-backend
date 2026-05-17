package com.fuzentrix.backend.dto.response.student;

import lombok.Getter;
import lombok.Setter;
import lombok.experimental.SuperBuilder;

@Getter
@Setter
@SuperBuilder
public class QuizItemDetailResponse extends ItemDetailResponse {
    private Integer passingScorePercentage;
    private Integer timeLimitSeconds;
    private int attemptsUsed;
    private boolean hasActiveAttempt;
    private boolean hasRevealedAnswers;
    private Integer bestScorePercentage;
}
