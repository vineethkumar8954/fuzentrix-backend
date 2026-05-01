package com.fuzentrix.backend.dto.request;

import com.fuzentrix.backend.enums.QuestionType;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

import java.util.List;

@Getter
@Setter
@Schema(description = "Request body for adding a question to a quiz")
public class CreateQuestionRequest {

    @NotBlank(message = "Question text is required")
    @Schema(description = "Question text", requiredMode = Schema.RequiredMode.REQUIRED)
    private String questionText;

    @NotNull(message = "questionType is required")
    @Schema(description = "Question type", requiredMode = Schema.RequiredMode.REQUIRED)
    private QuestionType questionType;

    @Min(value = 1, message = "Points must be at least 1")
    @Schema(description = "Points awarded for a correct answer (default 1)", example = "1")
    private int points = 1;

    @Schema(description = "S3 key of an image attached to the question (optional)")
    private String attachedImageS3Key;

    @Schema(description = "Answer options. Required for SINGLE_SELECT, MULTI_SELECT, TRUE_FALSE. " +
            "Null or empty for SHORT_ANSWER.")
    private List<QuestionOptionRequest> options;
}
