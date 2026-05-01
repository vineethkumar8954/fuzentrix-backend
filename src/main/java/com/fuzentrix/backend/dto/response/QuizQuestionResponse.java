package com.fuzentrix.backend.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Getter;
import lombok.Setter;

import java.util.List;

@Getter
@Setter
@Builder
@Schema(description = "Quiz question response including all answer options")
public class QuizQuestionResponse {

    @Schema(description = "Question ID")
    private Long id;

    @Schema(description = "Question text")
    private String questionText;

    @Schema(description = "Question type", example = "SINGLE_SELECT")
    private String questionType;

    @Schema(description = "Points awarded for a correct answer")
    private int points;

    @Schema(description = "Sort order within the quiz")
    private Integer sortOrder;

    @Schema(description = "S3 key of an image attached to the question")
    private String attachedImageS3Key;

    @Schema(description = "Answer options")
    private List<QuestionOptionResponse> options;
}
