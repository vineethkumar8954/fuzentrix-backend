package com.fuzentrix.backend.dto.response.student;

import lombok.Builder;
import lombok.Getter;

import java.time.OffsetDateTime;

@Getter
@Builder
public class CodePlaygroundResponse {
    private Long id;
    private String name;
    private Long languageId;
    private String languageName;
    private String languageIdentifier;
    private String fileExtension;
    private String code;
    private OffsetDateTime createdAt;
    private OffsetDateTime updatedAt;
}
