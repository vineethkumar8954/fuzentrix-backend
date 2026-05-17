package com.fuzentrix.backend.dto.response.student;

import lombok.Builder;
import lombok.Getter;
import lombok.Setter;

import java.util.List;

@Getter
@Setter
@Builder
public class QuestionResult {
    private Long questionId;
    private String questionText;
    private List<Long> selectedOptionIds;
    private Boolean isCorrect;
    private Integer pointsAwarded;

    // Only populated when isRevealed = true
    private List<Long> correctOptionIds;
    private String explanation;
}
