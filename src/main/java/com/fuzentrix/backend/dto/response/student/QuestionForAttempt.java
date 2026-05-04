package com.fuzentrix.backend.dto.response.student;

import com.fuzentrix.backend.enums.QuestionType;
import lombok.Builder;
import lombok.Getter;
import lombok.Setter;

import java.util.List;

@Getter
@Setter
@Builder
public class QuestionForAttempt {
    private Long questionId;
    private String questionText;
    private QuestionType questionType;
    private int points;
    private String attachedImageUrl;
    private List<OptionForAttempt> options;
}
