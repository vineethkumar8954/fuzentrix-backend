package com.fuzentrix.backend.entity;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotNull;
import lombok.*;

import java.time.OffsetDateTime;

@Entity
@Table(name = "video_contents")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class VideoContent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @NotNull
    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "item_id", nullable = false, unique = true)
    private SectionItem item;

    @Column(name = "s3_key")
    private String s3Key;

    @Column(name = "duration_seconds")
    private Long durationSeconds;

    @Column(name = "media_asset_id")
    private Long mediaAssetId;

    @Column(name = "transcript_text", columnDefinition = "TEXT")
    private String transcriptText;

    @Column(name = "transcript_summary", columnDefinition = "TEXT")
    private String transcriptSummary;

    @Column(name = "transcript_status")
    private String transcriptStatus;

    @Column(name = "transcript_generated_at")
    private OffsetDateTime transcriptGeneratedAt;
}
