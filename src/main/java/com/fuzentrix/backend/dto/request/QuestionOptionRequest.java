package com.fuzentrix.backend.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Schema(description = "A single answer option for a quiz question")
public class QuestionOptionRequest {

    @NotBlank(message = "Option text is required")
    @Schema(description = "Option text", requiredMode = Schema.RequiredMode.REQUIRED)
    private String optionText;

    @NotNull(message = "isCorrect is required")
    @Schema(description = "Whether this option is a correct answer", requiredMode = Schema.RequiredMode.REQUIRED)
    private Boolean isCorrect;

    @Schema(description = "Optional explanation shown after the quiz is submitted")
    private String explanation;

    @Schema(description = "S3 key of an image attached to this option (optional)")
    private String attachedImageS3Key;
}
