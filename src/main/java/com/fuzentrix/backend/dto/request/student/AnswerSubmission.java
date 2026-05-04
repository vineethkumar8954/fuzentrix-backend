package com.fuzentrix.backend.dto.request.student;

import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.List;

@Getter
@NoArgsConstructor
public class AnswerSubmission {
    private Long questionId;
    private List<Long> selectedOptionIds;
    private String shortAnswerText;
}
