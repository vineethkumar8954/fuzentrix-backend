package com.fuzentrix.backend.ai.model;

import java.util.List;

public record CourseChatItemContext(
        String title,
        String type,
        List<String> details) {
}
