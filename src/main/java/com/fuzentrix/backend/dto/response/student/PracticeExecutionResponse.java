package com.fuzentrix.backend.dto.response.student;

import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class PracticeExecutionResponse {

    private final String status;
    private final String stdout;
    private final String stderr;
    private final String compileOutput;
    private final Double timeMs;
    private final Integer memoryKb;

    public static PracticeExecutionResponse running() {
        return PracticeExecutionResponse.builder().status("RUNNING").build();
    }
}
