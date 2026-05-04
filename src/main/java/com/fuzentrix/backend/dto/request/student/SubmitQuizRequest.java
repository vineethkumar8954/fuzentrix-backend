package com.fuzentrix.backend.dto.request.student;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.List;

@Getter
@NoArgsConstructor
public class SubmitQuizRequest {

    @NotNull
    @Valid
    private List<AnswerSubmission> answers;
}
