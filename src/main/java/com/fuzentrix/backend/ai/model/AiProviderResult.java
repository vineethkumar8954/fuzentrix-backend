package com.fuzentrix.backend.ai.model;

public record AiProviderResult(
        String provider,
        String model,
        String content) {
}
