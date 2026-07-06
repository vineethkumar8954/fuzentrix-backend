package com.fuzentrix.backend.dto.response.student;

public record LanguageResponse(
        Long id,
        String name,
        String identifier,
        String fileExtension
) {}
