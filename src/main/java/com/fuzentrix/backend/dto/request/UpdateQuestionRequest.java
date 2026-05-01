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
@Schema(description = "Request body for updating a quiz question. Performs a full replace — all options are replaced.")
public class UpdateQuestionRequest {

    @NotBlank(message = "Question text is required")
    @Schema(description = "Question text", requiredMode = Schema.RequiredMode.REQUIRED)
    private String questionText;

    @NotNull(message = "questionType is required")
    @Schema(description = "Question type (can be changed — triggers full option replacement)",
            requiredMode = Schema.RequiredMode.REQUIRED)
    private QuestionType questionType;

    @Min(value = 1, message = "Points must be at least 1")
    @Schema(description = "Points awarded for a correct answer", example = "1")
    private int points = 1;

    @Schema(description = "S3 key of an image attached to the question (optional)")
    private String attachedImageS3Key;

    @Schema(description = "Replacement options. All existing options are deleted and these are inserted.")
    private List<QuestionOptionRequest> options;
}
