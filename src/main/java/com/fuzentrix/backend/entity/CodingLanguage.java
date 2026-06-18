package com.fuzentrix.backend.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.OffsetDateTime;

@Entity
@Table(name = "coding_languages")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CodingLanguage {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false, unique = true)
    private String identifier;

    @Column(name = "judge0_language_id", nullable = false)
    private int judge0LanguageId;

    @Column(name = "file_extension", nullable = false)
    private String fileExtension;

    @Column(name = "default_time_limit_ms", nullable = false)
    private int defaultTimeLimitMs;

    @Column(name = "default_memory_limit_mb", nullable = false)
    private int defaultMemoryLimitMb;

    @Column(name = "is_active", nullable = false)
    @Builder.Default
    private boolean active = true;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        if (createdAt == null) {
            createdAt = OffsetDateTime.now();
        }
    }
}
