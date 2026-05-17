package com.fuzentrix.backend.dto.response.student;

import lombok.Getter;
import lombok.Setter;
import lombok.experimental.SuperBuilder;

@Getter
@Setter
@SuperBuilder
public class CodingTaskItemDetailResponse extends ItemDetailResponse {
    private String problemStatement;
    private String starterCode;
    // expectedOutput intentionally excluded — instructor-only
}
