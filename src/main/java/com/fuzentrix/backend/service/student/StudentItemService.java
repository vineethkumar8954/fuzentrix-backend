package com.fuzentrix.backend.service.student;

import com.fuzentrix.backend.dto.response.student.*;
import com.fuzentrix.backend.entity.*;
import com.fuzentrix.backend.enums.*;
import com.fuzentrix.backend.exception.ConflictException;
import com.fuzentrix.backend.exception.ResourceNotFoundException;
import com.fuzentrix.backend.exception.UnauthorizedException;
import com.fuzentrix.backend.repository.*;
import com.fuzentrix.backend.service.S3StorageService;
import com.fuzentrix.backend.service.media.StreamTokenService;
import com.fuzentrix.backend.util.S3KeyGenerator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class StudentItemService {

    private final EnrollmentRepository enrollmentRepository;
    private final CourseRepository courseRepository;
    private final SectionItemRepository itemRepository;
    private final StudentProgressRepository progressRepository;
    private final VideoContentRepository videoContentRepository;
    private final ResourceContentRepository resourceContentRepository;
    private final QuizRepository quizRepository;
    private final CodingTaskRepository codingTaskRepository;
    private final StudentQuizAttemptRepository attemptRepository;
    private final S3StorageService storageService;
    private final StreamTokenService streamTokenService;
    private final MediaAssetRepository mediaAssetRepository;
    private final ProgressRecalculationService progressRecalcService;
    private final S3KeyGenerator s3KeyGenerator;

    @Value("${cdn.base-url}")
    private String cdnBaseUrl;

    // ---------------------------------------------------------------
    // GET /api/v1/student/courses/{courseId}/items/{itemId}
    // ---------------------------------------------------------------
    @Transactional
    public ItemDetailResponse getItemDetail(UUID courseId, Long itemId, UUID userId) {
        Enrollment enrollment = requireActiveEnrollment(userId, courseId);
        SectionItem item = requirePublishedItem(itemId, courseId);
        requireItemUnlocked(enrollment, item, courseId);

        progressRecalcService.touchLastAccessed(enrollment);

        StudentProgress progress = progressRepository
                .findByEnrollmentIdAndItemId(enrollment.getId(), itemId)
                .orElse(null);

        boolean isCompleted = progress != null && progress.getStatus() == ProgressStatus.COMPLETED;

        return switch (item.getItemType()) {
            case VIDEO       -> buildVideoDetail(item, progress, isCompleted, courseId);
            case RESOURCE    -> buildResourceDetail(item, progress, isCompleted, courseId);
            case QUIZ        -> buildQuizDetail(item, progress, isCompleted, enrollment.getId());
            case CODING_TASK -> buildCodingTaskDetail(item, isCompleted);
        };
    }

    // ---------------------------------------------------------------
    // GET /api/v1/student/courses/{courseId}/items/{itemId}/stream
    // ---------------------------------------------------------------
    @Transactional(readOnly = true)
    public StudentStreamUrlResponse getStreamUrl(UUID courseId, Long itemId, UUID userId) {
        Enrollment enrollment = requireActiveEnrollment(userId, courseId);
        SectionItem item = requirePublishedItem(itemId, courseId);
        requireItemUnlocked(enrollment, item, courseId);

        if (item.getItemType() != ItemType.VIDEO) {
            throw new ResourceNotFoundException("Item is not a video");
        }

        VideoContent videoContent = videoContentRepository.findByItemId(itemId)
                .orElseThrow(() -> new ResourceNotFoundException("Video content not found"));

        Long mediaAssetId = videoContent.getMediaAssetId();
        if (mediaAssetId == null) {
            throw new ConflictException("Video is still processing");
        }

        MediaAsset mediaAsset = mediaAssetRepository.findById(mediaAssetId)
                .orElseThrow(() -> new ResourceNotFoundException("Media asset not found"));

        if (mediaAsset.getUploadStatus() != UploadStatus.READY) {
            throw new ConflictException("Video is still processing");
        }

        StreamTokenService.StreamToken streamToken = streamTokenService.generate(mediaAsset.getPublicId());
        String manifestKey = manifestKeyFor(mediaAsset);
        String manifestUrl = buildManifestUrl(manifestKey, mediaAsset.getPublicId(), streamToken.expiry());

        return StudentStreamUrlResponse.builder()
                .manifestUrl(manifestUrl)
                .token(streamToken.token())
                .expiry(streamToken.expiry())
                .refreshUrl("/api/v1/student/courses/" + courseId + "/items/" + itemId + "/stream")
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

    // ---------------------------------------------------------------
    // GET /api/v1/student/courses/{courseId}/items/{itemId}/resource
    // ---------------------------------------------------------------
    @Transactional(readOnly = true)
    public ResourceAccessResponse getResourceAccess(UUID courseId, Long itemId, UUID userId) {
        Enrollment enrollment = requireActiveEnrollment(userId, courseId);
        SectionItem item = requirePublishedItem(itemId, courseId);
        requireItemUnlocked(enrollment, item, courseId);

        if (item.getItemType() != ItemType.RESOURCE) {
            throw new ResourceNotFoundException("Item is not a resource");
        }

        ResourceContent resourceContent = resourceContentRepository.findByItemId(itemId)
                .orElseThrow(() -> new ResourceNotFoundException("Resource content not found"));

        if (resourceContent.getResourceType() == ResourceType.LINK) {
            return ResourceAccessResponse.builder()
                    .resourceType(ResourceType.LINK)
                    .resourceUrl(resourceContent.getFileUrl())
                    .build();
        }

        OffsetDateTime expiresAt = OffsetDateTime.now().plusMinutes(15);
        String presignedUrl = storageService.getPresignedUrl(resourceContent.getFileUrl());

        return ResourceAccessResponse.builder()
                .resourceType(resourceContent.getResourceType())
                .resourceUrl(presignedUrl)
                .expiresAt(expiresAt)
                .build();
    }

    // ---------------------------------------------------------------
    // Access control helpers — package-private for VideoProgressService,
    // ResourceProgressService, ItemReviewService (same package)
    // ---------------------------------------------------------------

    public Enrollment requireActiveEnrollment(UUID userId, UUID courseId) {
        Course course = courseRepository.findByIdAndIsDeletedFalse(courseId)
                .orElseThrow(() -> new ResourceNotFoundException("Course not found"));

        if (course.getStatus() != PublishStatus.PUBLISHED) {
            throw new ResourceNotFoundException("Course not found");
        }

        Enrollment enrollment = enrollmentRepository.findByUserIdAndCourseId(userId, courseId)
                .orElseThrow(() -> new UnauthorizedException("Not enrolled in this course"));

        if (enrollment.getStatus() == EnrollmentStatus.REVOKED) {
            throw new UnauthorizedException("Enrollment has been revoked");
        }
        return enrollment;
    }

    SectionItem requirePublishedItem(Long itemId, UUID courseId) {
        SectionItem item = itemRepository.findByIdAndSectionCourseIdAndIsDeletedFalse(itemId, courseId)
                .orElseThrow(() -> new ResourceNotFoundException("Item not found"));

        if (item.getStatus() != PublishStatus.PUBLISHED) {
            throw new ResourceNotFoundException("Item not found");
        }
        if ((item.getSection().getStatus() != PublishStatus.PUBLISHED
                && item.getSection().getStatus() != PublishStatus.PENDING_DELETE)
                || Boolean.TRUE.equals(item.getSection().getIsDeleted())) {
            throw new ResourceNotFoundException("Item not found");
        }
        return item;
    }

    private void requireItemUnlocked(Enrollment enrollment, SectionItem item, UUID courseId) {
        if (!progressRecalcService.isItemUnlocked(enrollment, item, courseId)) {
            throw new UnauthorizedException("Item is locked");
        }
    }

    // ---------------------------------------------------------------
    // Detail builders
    // ---------------------------------------------------------------

    private VideoItemDetailResponse buildVideoDetail(
            SectionItem item, StudentProgress progress, boolean isCompleted, UUID courseId) {

        VideoContent vc = videoContentRepository.findByItemId(item.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Video content not found"));

        Long durationSeconds = vc.getDurationSeconds();
        Integer highest = progress != null ? progress.getHighestWatchedPositionSeconds() : null;
        Integer watchPercentage = null;
        if (highest != null && durationSeconds != null && durationSeconds > 0) {
            watchPercentage = (int) Math.floor((double) highest / durationSeconds * 100);
        }

        return VideoItemDetailResponse.builder()
                .itemId(item.getId())
                .title(item.getTitle())
                .itemType(ItemType.VIDEO)
                .isCompleted(isCompleted)
                .durationSeconds(durationSeconds)
                .resumePositionSeconds(progress != null ? progress.getLastWatchedPositionSeconds() : null)
                .highestWatchedPositionSeconds(highest)
                .watchPercentage(watchPercentage)
                .completionSource(progress != null ? progress.getCompletionSource() : null)
                .streamUrl("/api/v1/student/courses/" + courseId + "/items/" + item.getId() + "/stream")
                .refreshUrl("/api/v1/student/courses/" + courseId + "/items/" + item.getId() + "/stream")
                .build();
    }

    private ResourceItemDetailResponse buildResourceDetail(
            SectionItem item, StudentProgress progress, boolean isCompleted, UUID courseId) {

        ResourceContent rc = resourceContentRepository.findByItemId(item.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Resource content not found"));

        String accessUrl = null;
        String externalUrl = null;
        if (rc.getResourceType() == ResourceType.LINK) {
            externalUrl = rc.getFileUrl();
        } else {
            accessUrl = "/api/v1/student/courses/" + courseId + "/items/" + item.getId() + "/resource";
        }

        return ResourceItemDetailResponse.builder()
                .itemId(item.getId())
                .title(item.getTitle())
                .itemType(ItemType.RESOURCE)
                .isCompleted(isCompleted)
                .resourceType(rc.getResourceType())
                .accessUrl(accessUrl)
                .externalUrl(externalUrl)
                .build();
    }

    private QuizItemDetailResponse buildQuizDetail(
            SectionItem item, StudentProgress progress, boolean isCompleted, UUID enrollmentId) {

        Quiz quiz = quizRepository.findByItemId(item.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Quiz not found"));

        boolean hasActiveAttempt = false;
        boolean hasRevealedAnswers = false;
        Integer bestScore = null;
        int attemptsUsed = 0;

        if (progress != null) {
            Long progressId = progress.getId();
            hasActiveAttempt = attemptRepository.findOpenAttemptByProgressId(progressId).isPresent();
            hasRevealedAnswers = attemptRepository.existsByProgressIdAndIsFinalTrue(progressId);
            attemptsUsed = (int) attemptRepository.countSubmittedByProgressId(progressId);
            bestScore = attemptRepository.findSubmittedByProgressId(progressId)
                    .stream()
                    .map(StudentQuizAttempt::getScorePercentage)
                    .filter(s -> s != null)
                    .max(Integer::compareTo)
                    .orElse(null);
        }

        return QuizItemDetailResponse.builder()
                .itemId(item.getId())
                .title(item.getTitle())
                .itemType(ItemType.QUIZ)
                .isCompleted(isCompleted)
                .passingScorePercentage(quiz.getPassingScorePercentage())
                .timeLimitSeconds(quiz.getTimeLimitSeconds())
                .attemptsUsed(attemptsUsed)
                .hasActiveAttempt(hasActiveAttempt)
                .hasRevealedAnswers(hasRevealedAnswers)
                .bestScorePercentage(bestScore)
                .build();
    }

    private CodingTaskItemDetailResponse buildCodingTaskDetail(SectionItem item, boolean isCompleted) {
        CodingTask ct = codingTaskRepository.findByItemId(item.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Coding task not found"));

        return CodingTaskItemDetailResponse.builder()
                .itemId(item.getId())
                .title(item.getTitle())
                .itemType(ItemType.CODING_TASK)
                .isCompleted(isCompleted)
                .problemStatement(ct.getProblemStatement())
                .starterCode(ct.getStarterCode())
                .build();
    }
}
