package com.fuzentrix.backend.dto.response;

import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AttentionItemDto {
    private String type;        // "needs_revision" | "media_failed" | "quiz_empty"
    private String id;
    private String title;
    private String desc;
    private String actionText;
    private String courseId;
}
