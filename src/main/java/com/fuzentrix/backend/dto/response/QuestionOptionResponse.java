package com.fuzentrix.backend.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Builder
@Schema(description = "Quiz question option response")
public class QuestionOptionResponse {

    @Schema(description = "Option ID")
    private Long id;

    @Schema(description = "Option text")
    private String optionText;

    @Schema(description = "Whether this option is correct")
    private Boolean isCorrect;

    @Schema(description = "Explanation shown after submission")
    private String explanation;

    @Schema(description = "S3 key of an image attached to this option")
    private String attachedImageS3Key;
}
