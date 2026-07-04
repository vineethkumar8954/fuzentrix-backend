package com.fuzentrix.backend.service.admin;

import com.fuzentrix.backend.dto.response.admin.AdminItemPreviewResponse;
import com.fuzentrix.backend.entity.MediaAsset;
import com.fuzentrix.backend.entity.Quiz;
import com.fuzentrix.backend.entity.QuizQuestion;
import com.fuzentrix.backend.entity.QuestionOption;
import com.fuzentrix.backend.entity.ResourceContent;
import com.fuzentrix.backend.entity.SectionItem;
import com.fuzentrix.backend.entity.VideoContent;
import com.fuzentrix.backend.enums.ResourceType;
import com.fuzentrix.backend.enums.UploadStatus;
import com.fuzentrix.backend.exception.ResourceNotFoundException;
import com.fuzentrix.backend.repository.CodingTaskRepository;
import com.fuzentrix.backend.repository.MediaAssetRepository;
import com.fuzentrix.backend.repository.QuizQuestionRepository;
import com.fuzentrix.backend.repository.QuizRepository;
import com.fuzentrix.backend.repository.ResourceContentRepository;
import com.fuzentrix.backend.repository.SectionItemRepository;
import com.fuzentrix.backend.repository.VideoContentRepository;
import com.fuzentrix.backend.service.StorageService;
import com.fuzentrix.backend.service.media.StreamTokenService;
import com.fuzentrix.backend.util.S3KeyGenerator;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AdminItemPreviewService {

    private final SectionItemRepository sectionItemRepository;
    private final VideoContentRepository videoContentRepository;
    private final ResourceContentRepository resourceContentRepository;
    private final QuizRepository quizRepository;
    private final QuizQuestionRepository quizQuestionRepository;
    private final CodingTaskRepository codingTaskRepository;
    private final MediaAssetRepository mediaAssetRepository;
    private final StorageService storageService;
    private final StreamTokenService streamTokenService;
    private final S3KeyGenerator s3KeyGenerator;

    @Value("${cdn.base-url}")
    private String cdnBaseUrl;

    @Transactional(readOnly = true)
    public AdminItemPreviewResponse previewItem(UUID courseId, Long itemId) {
        SectionItem item = sectionItemRepository.findByIdAndSectionCourseIdAndIsDeletedFalse(itemId, courseId)
                .orElseThrow(() -> new ResourceNotFoundException("Item not found"));

        AdminItemPreviewResponse.AdminItemPreviewResponseBuilder builder = AdminItemPreviewResponse.builder()
                .itemId(item.getId())
                .title(item.getTitle())
                .itemType(item.getItemType().name())
                .status(item.getStatus().name())
                .sortOrder(item.getSortOrder())
                .contentReleaseTrack(item.getContentReleaseTrack().name())
                .availableAt(item.getAvailableAt());

        switch (item.getItemType()) {
            case VIDEO -> builder.video(buildVideoPreview(item));
            case RESOURCE -> builder.resource(buildResourcePreview(item));
            case QUIZ -> builder.quiz(buildQuizPreview(item));
            case CODING_TASK -> builder.codingTask(buildCodingTaskPreview(item));
        }

        return builder.build();
    }

    private AdminItemPreviewResponse.VideoPreview buildVideoPreview(SectionItem item) {
        VideoContent videoContent = videoContentRepository.findByItemId(item.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Video content not found"));

        UUID mediaAssetPublicId = null;
        String manifestUrl = null;
        String token = null;
        Long expiry = null;

        if (videoContent.getMediaAssetId() != null) {
            MediaAsset mediaAsset = mediaAssetRepository.findByIdAndIsDeletedFalse(videoContent.getMediaAssetId())
                    .orElse(null);
            if (mediaAsset != null) {
                mediaAssetPublicId = mediaAsset.getPublicId();
                if (mediaAsset.getUploadStatus() == UploadStatus.READY) {
                    StreamTokenService.StreamToken streamToken = streamTokenService.generate(mediaAsset.getPublicId());
                    manifestUrl = buildManifestUrl(manifestKeyFor(mediaAsset), mediaAsset.getPublicId(), streamToken.expiry());
                    token = streamToken.token();
                    expiry = streamToken.expiry();
                }
            }
        }

        return AdminItemPreviewResponse.VideoPreview.builder()
                .durationSeconds(videoContent.getDurationSeconds())
                .mediaAssetPublicId(mediaAssetPublicId)
                .manifestUrl(manifestUrl)
                .token(token)
                .expiry(expiry)
                .build();
    }

    private String buildManifestUrl(String manifestKey, UUID assetId, long expiry) {
        String base = cdnBaseUrl.endsWith("/") ? cdnBaseUrl.substring(0, cdnBaseUrl.length() - 1) : cdnBaseUrl;
        if (base.endsWith("/api/v1/media/hls")) {
            return base + "?key=" + encode(manifestKey) + "&assetId=" + assetId + "&exp=" + expiry;
        }
        return base + "/" + manifestKey + "?assetId=" + assetId + "&exp=" + expiry;
    }

    private String manifestKeyFor(MediaAsset mediaAsset) {
        if (mediaAsset.getManifestKey() != null && !mediaAsset.getManifestKey().isBlank()) {
            return mediaAsset.getManifestKey();
        }
        return s3KeyGenerator.generateHlsPrefix(mediaAsset.getCourseId(), mediaAsset.getPublicId()) + "master.m3u8";
    }

    private String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private AdminItemPreviewResponse.ResourcePreview buildResourcePreview(SectionItem item) {
        ResourceContent resourceContent = resourceContentRepository.findByItemId(item.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Resource content not found"));

        if (resourceContent.getResourceType() == ResourceType.LINK) {
            return AdminItemPreviewResponse.ResourcePreview.builder()
                    .resourceType(resourceContent.getResourceType().name())
                    .resourceUrl(resourceContent.getFileUrl())
                    .build();
        }

        OffsetDateTime expiresAt = OffsetDateTime.now().plusMinutes(15);
        String presignedUrl = storageService.getPresignedUrl(resourceContent.getFileUrl());

        return AdminItemPreviewResponse.ResourcePreview.builder()
                .resourceType(resourceContent.getResourceType().name())
                .resourceUrl(presignedUrl)
                .expiresAt(expiresAt)
                .build();
    }

    private AdminItemPreviewResponse.QuizPreview buildQuizPreview(SectionItem item) {
        Quiz quiz = quizRepository.findByItemId(item.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Quiz not found"));

        List<QuizQuestion> questions = quizQuestionRepository.findByQuizIdWithOptions(quiz.getId());

        return AdminItemPreviewResponse.QuizPreview.builder()
                .passingScorePercentage(quiz.getPassingScorePercentage())
                .maxAttempts(quiz.getMaxAttempts())
                .timeLimitSeconds(quiz.getTimeLimitSeconds())
                .questions(questions.stream().map(this::toQuestionPreview).toList())
                .build();
    }

    private AdminItemPreviewResponse.QuizQuestionPreview toQuestionPreview(QuizQuestion question) {
        return AdminItemPreviewResponse.QuizQuestionPreview.builder()
                .id(question.getId())
                .questionText(question.getQuestionText())
                .questionType(question.getQuestionType().name())
                .points(question.getPoints())
                .sortOrder(question.getSortOrder())
                .attachedImageUrl(presignIfPresent(question.getAttachedImageS3Key()))
                .options(question.getOptions().stream().map(this::toOptionPreview).toList())
                .build();
    }

    private AdminItemPreviewResponse.QuizOptionPreview toOptionPreview(QuestionOption option) {
        return AdminItemPreviewResponse.QuizOptionPreview.builder()
                .id(option.getId())
                .optionText(option.getOptionText())
                .isCorrect(option.getIsCorrect())
                .explanation(option.getExplanation())
                .attachedImageUrl(presignIfPresent(option.getAttachedImageS3Key()))
                .build();
    }

    private AdminItemPreviewResponse.CodingTaskPreview buildCodingTaskPreview(SectionItem item) {
        return codingTaskRepository.findByItemId(item.getId())
                .map(task -> AdminItemPreviewResponse.CodingTaskPreview.builder()
                        .problemStatement(task.getProblemStatement())
                        .starterCode(task.getStarterCode())
                        .expectedOutput(task.getExpectedOutput())
                        .build())
                .orElseThrow(() -> new ResourceNotFoundException("Coding task not found"));
    }

    private String presignIfPresent(String s3Key) {
        if (s3Key == null || s3Key.isBlank()) {
            return null;
        }
        return storageService.getPresignedUrl(s3Key);
    }
}
