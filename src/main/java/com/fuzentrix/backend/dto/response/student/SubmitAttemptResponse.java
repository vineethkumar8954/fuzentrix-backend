package com.fuzentrix.backend.dto.response.student;

import com.fuzentrix.backend.enums.QuizSubmissionMode;
import lombok.Builder;
import lombok.Getter;
import lombok.Setter;

import java.util.List;

@Getter
@Setter
@Builder
public class SubmitAttemptResponse {
    private Long attemptId;
    private boolean isRevealed;
    private QuizSubmissionMode submissionMode;
    private int scorePercentage;
    private boolean isPassing;
    private int courseCompletionPercentage;
    private String status;
    private boolean newlyCompletedItem;
    private boolean itemUnlocked;
    private Long newlyUnlockedItemId;
    private List<QuestionResult> results;
}
