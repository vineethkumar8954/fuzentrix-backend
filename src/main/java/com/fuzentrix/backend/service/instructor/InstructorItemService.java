package com.fuzentrix.backend.service.instructor;

import com.fuzentrix.backend.dto.request.CreateItemRequest;
import com.fuzentrix.backend.dto.request.UpdateItemRequest;
import com.fuzentrix.backend.dto.response.ItemDetailResponse;
import com.fuzentrix.backend.dto.response.SectionItemResponse;
import com.fuzentrix.backend.entity.*;
import com.fuzentrix.backend.enums.PublishStatus;
import com.fuzentrix.backend.enums.ResourceType;
import com.fuzentrix.backend.enums.UploadStatus;
import com.fuzentrix.backend.exception.BadRequestException;
import com.fuzentrix.backend.exception.ResourceNotFoundException;
import com.fuzentrix.backend.repository.*;
import com.fuzentrix.backend.security.CourseAuthorizationHelper;
import com.fuzentrix.backend.security.ResourceOwnershipValidator;
import com.fuzentrix.backend.service.CourseContentGuard;
import com.fuzentrix.backend.enums.ProgressStatus;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.*;

@Slf4j
@Service
@RequiredArgsConstructor
public class InstructorItemService {

    private final SectionItemRepository itemRepository;
    private final VideoContentRepository videoContentRepository;
    private final ResourceContentRepository resourceContentRepository;
    private final QuizRepository quizRepository;
    private final CodingTaskRepository codingTaskRepository;
    private final MediaAssetRepository mediaAssetRepository;
    private final ReviewLogRepository reviewLogRepository;
    private final StudentProgressRepository progressRepository;
    private final CourseAuthorizationHelper authHelper;
    private final ResourceOwnershipValidator resourceValidator;
    private final CourseContentGuard contentGuard;

    @Transactional
    public SectionItemResponse createItem(UUID courseId, Long sectionId, CreateItemRequest req, UUID userId) {
        authHelper.loadAndAuthorize(courseId, userId);
        CourseSection section = resourceValidator.validateSection(sectionId, courseId);

        int sortOrder = itemRepository.findMaxSortOrderBySectionId(sectionId) + 1;

        SectionItem item = SectionItem.builder()
                .section(section)
                .title(req.getTitle())
                .itemType(req.getItemType())
                .sortOrder(sortOrder)
                .status(PublishStatus.DRAFT)
                .build();
        item.setCreatedBy(userId);
        item.setUpdatedBy(userId);
        SectionItem savedItem = itemRepository.save(item);

        log.debug("Created section item id={} type={} in course={}", savedItem.getId(), req.getItemType(), courseId);
        createContentForItem(savedItem, req, courseId);

        return toSectionItemResponse(savedItem);
    }

    @Transactional(readOnly = true)
    public List<SectionItemResponse> listItems(UUID courseId, Long sectionId, UUID userId) {
        authHelper.loadAndAuthorize(courseId, userId);
        resourceValidator.validateSection(sectionId, courseId);
        return itemRepository.findBySectionIdAndIsDeletedFalseOrderBySortOrderAsc(sectionId)
                .stream().map(this::toSectionItemResponse).toList();
    }

    @Transactional(readOnly = true)
    public ItemDetailResponse getItem(UUID courseId, Long itemId, UUID userId) {
        authHelper.loadAndAuthorize(courseId, userId);
        SectionItem item = resourceValidator.validateItem(itemId, courseId);
        return toItemDetailResponse(item);
    }

    @Transactional
    public SectionItemResponse updateItem(UUID courseId, Long itemId, UpdateItemRequest req, UUID userId) {
        authHelper.loadAndAuthorize(courseId, userId);
        SectionItem item = resourceValidator.validateItem(itemId, courseId);
        contentGuard.assertItemMutable(item);

        item.setTitle(req.getTitle());
        item.setUpdatedBy(userId);
        itemRepository.save(item);

        updateContentForItem(item, req, courseId);

        return toSectionItemResponse(item);
    }

    @Transactional
    public void deleteItem(UUID courseId, Long itemId, UUID userId) {
        authHelper.loadAndAuthorize(courseId, userId);
        SectionItem item = resourceValidator.validateItem(itemId, courseId);
        contentGuard.assertItemMutable(item);

        if (progressRepository.existsCompletedByItemId(itemId, ProgressStatus.COMPLETED)) {
            throw new BadRequestException("Cannot delete an item that students have completed.");
        }

        item.setIsDeleted(true);
        item.setSortOrder(null);
        item.setUpdatedBy(userId);
        item.setDeletedAt(OffsetDateTime.now());
        item.setDeletedBy(userId);
        itemRepository.save(item);
    }

    @Transactional
    public SectionItemResponse updateItemStatus(UUID courseId, Long itemId, String action, UUID userId) {
        authHelper.loadAndAuthorize(courseId, userId);
        SectionItem item = resourceValidator.validateItem(itemId, courseId);

        String upperAction = action.toUpperCase();
        switch (upperAction) {
            case "SUBMIT_FOR_REVIEW" -> {
                if (item.getStatus() != PublishStatus.DRAFT && item.getStatus() != PublishStatus.NEEDS_REVISION) {
                    throw new BadRequestException(
                            "Cannot submit for review from status: " + item.getStatus() + ". Required: DRAFT or NEEDS_REVISION");
                }
                item.setStatus(PublishStatus.IN_REVIEW);
            }
            case "WITHDRAW" -> {
                if (item.getStatus() != PublishStatus.IN_REVIEW) {
                    throw new BadRequestException(
                            "Cannot withdraw from status: " + item.getStatus() + ". Required: IN_REVIEW");
                }
                item.setStatus(PublishStatus.DRAFT);
            }
            default -> throw new BadRequestException(
                    "Unknown action: " + action + ". Allowed: SUBMIT_FOR_REVIEW, WITHDRAW");
        }

        item.setUpdatedBy(userId);
        return toSectionItemResponse(itemRepository.save(item));
    }

    @Transactional
    public List<SectionItemResponse> reorderItems(UUID courseId, Long sectionId, List<Long> itemIds, UUID userId) {
        authHelper.loadAndAuthorize(courseId, userId);
        resourceValidator.validateSection(sectionId, courseId);

        if (itemIds.size() != new HashSet<>(itemIds).size()) {
            throw new BadRequestException("Duplicate item IDs in reorder request");
        }

        List<SectionItem> existingItems =
                itemRepository.findBySectionIdAndIsDeletedFalseOrderBySortOrderAsc(sectionId);

        Set<Long> existingIds = new HashSet<>();
        existingItems.forEach(i -> existingIds.add(i.getId()));

        if (!new HashSet<>(itemIds).equals(existingIds)) {
            throw new BadRequestException("Must include all and only items belonging to this section");
        }

        Map<Long, SectionItem> itemMap = new HashMap<>();
        existingItems.forEach(i -> itemMap.put(i.getId(), i));

        List<SectionItem> reordered = new ArrayList<>();
        for (int i = 0; i < itemIds.size(); i++) {
            SectionItem sectionItem = itemMap.get(itemIds.get(i));
            sectionItem.setSortOrder(i + 1);
            sectionItem.setUpdatedBy(userId);
            reordered.add(sectionItem);
        }

        return itemRepository.saveAll(reordered).stream().map(this::toSectionItemResponse).toList();
    }

    // -------------------------------------------------------------------------
    // Content creation / update helpers
    // -------------------------------------------------------------------------

    private void createContentForItem(SectionItem item, CreateItemRequest req, UUID courseId) {
        switch (item.getItemType()) {
            case VIDEO -> {
                MediaAsset asset = validateMediaForLinking(req.getMediaAssetPublicId(), courseId);
                // s3Key is null until transcoding completes (READY); backfilled by VideoProcessingHelper.markReady()
                videoContentRepository.save(VideoContent.builder()
                        .item(item)
                        .mediaAssetId(asset.getId())
                        .s3Key(asset.getUploadStatus() == UploadStatus.READY ? asset.getS3Key() : null)
                        .build());
                log.info("Linked video item id={} to mediaAsset publicId={} status={}",
                        item.getId(), asset.getPublicId(), asset.getUploadStatus());
            }
            case RESOURCE -> {
                ResourceType resourceType = req.getResourceType() != null
                        ? ResourceType.valueOf(req.getResourceType())
                        : null;
                String fileUrl;
                if (req.getMediaAssetPublicId() != null) {
                    MediaAsset asset = validateMediaForLinking(req.getMediaAssetPublicId(), courseId);
                    fileUrl = asset.getS3Key();
                } else {
                    fileUrl = req.getFileUrl();
                }
                resourceContentRepository.save(ResourceContent.builder()
                        .item(item)
                        .fileUrl(fileUrl)
                        .resourceType(resourceType)
                        .build());
            }
            case QUIZ -> quizRepository.save(Quiz.builder()
                    .item(item)
                    .passingScorePercentage(req.getPassingScorePercentage())
                    .maxAttempts(req.getMaxAttempts())
                    .timeLimitSeconds(req.getTimeLimitSeconds())
                    .build());
            case CODING_TASK -> codingTaskRepository.save(CodingTask.builder()
                    .item(item)
                    .problemStatement(req.getProblemStatement())
                    .starterCode(req.getStarterCode())
                    .expectedOutput(req.getExpectedOutput())
                    .build());
        }
    }

    private void updateContentForItem(SectionItem item, UpdateItemRequest req, UUID courseId) {
        switch (item.getItemType()) {
            case VIDEO -> {
                if (req.getMediaAssetPublicId() != null) {
                    MediaAsset asset = validateMediaForLinking(req.getMediaAssetPublicId(), courseId);
                    VideoContent video = videoContentRepository.findByItemId(item.getId())
                            .orElseThrow(() -> new ResourceNotFoundException("Video content not found"));
                    boolean videoReplaced = !asset.getId().equals(video.getMediaAssetId());
                    video.setMediaAssetId(asset.getId());
                    // Only set s3Key immediately if already transcoded; otherwise wait for markReady()
                    if (asset.getUploadStatus() == UploadStatus.READY) {
                        video.setS3Key(asset.getS3Key());
                    }
                    videoContentRepository.save(video);
                    if (videoReplaced) {
                        progressRepository.deleteAllByItemId(item.getId());
                        log.info("Video replaced for item id={} — cleared student progress", item.getId());
                    }
                    log.info("Re-linked video item id={} to mediaAsset publicId={} status={}",
                            item.getId(), asset.getPublicId(), asset.getUploadStatus());
                }
            }
            case RESOURCE -> {
                ResourceContent resource = resourceContentRepository.findByItemId(item.getId())
                        .orElseThrow(() -> new ResourceNotFoundException("Resource content not found"));
                if (req.getMediaAssetPublicId() != null) {
                    MediaAsset asset = validateMediaForLinking(req.getMediaAssetPublicId(), courseId);
                    resource.setFileUrl(asset.getS3Key());
                } else if (req.getFileUrl() != null) {
                    resource.setFileUrl(req.getFileUrl());
                }
                if (req.getResourceType() != null) {
                    resource.setResourceType(ResourceType.valueOf(req.getResourceType()));
                }
                resourceContentRepository.save(resource);
            }
            case QUIZ -> {
                Quiz quiz = quizRepository.findByItemId(item.getId())
                        .orElseThrow(() -> new ResourceNotFoundException("Quiz not found"));
                if (req.getPassingScorePercentage() != null) {
                    quiz.setPassingScorePercentage(req.getPassingScorePercentage());
                }
                if (req.getMaxAttempts() != null) {
                    quiz.setMaxAttempts(req.getMaxAttempts());
                }
                if (req.isClearTimeLimitSeconds()) {
                    quiz.setTimeLimitSeconds(null);
                } else if (req.getTimeLimitSeconds() != null) {
                    quiz.setTimeLimitSeconds(req.getTimeLimitSeconds());
                }
                quizRepository.save(quiz);
            }
            case CODING_TASK -> {
                CodingTask task = codingTaskRepository.findByItemId(item.getId())
                        .orElseThrow(() -> new ResourceNotFoundException("Coding task not found"));
                if (req.getProblemStatement() != null) task.setProblemStatement(req.getProblemStatement());
                if (req.getStarterCode() != null) task.setStarterCode(req.getStarterCode());
                if (req.getExpectedOutput() != null) task.setExpectedOutput(req.getExpectedOutput());
                codingTaskRepository.save(task);
            }
        }
    }

    // -------------------------------------------------------------------------
    // Response mappers
    // -------------------------------------------------------------------------

    private ItemDetailResponse toItemDetailResponse(SectionItem item) {
        Map<String, Object> content = new LinkedHashMap<>();
        switch (item.getItemType()) {
            case VIDEO -> videoContentRepository.findByItemId(item.getId()).ifPresent(v -> {
                content.put("s3Key", v.getS3Key());
                content.put("durationSeconds", v.getDurationSeconds());
                content.put("mediaAssetId", v.getMediaAssetId());
                if (v.getMediaAssetId() != null) {
                    mediaAssetRepository.findByIdAndIsDeletedFalse(v.getMediaAssetId())
                            .ifPresent(ma -> content.put("mediaAssetPublicId", ma.getPublicId().toString()));
                }
            });
            case RESOURCE -> resourceContentRepository.findByItemId(item.getId()).ifPresent(r -> {
                content.put("fileUrl", r.getFileUrl());
                content.put("resourceType", r.getResourceType() != null ? r.getResourceType().name() : null);
            });
            case QUIZ -> quizRepository.findByItemId(item.getId()).ifPresent(q -> {
                content.put("passingScorePercentage", q.getPassingScorePercentage());
                content.put("timeLimitSeconds", q.getTimeLimitSeconds());
            });
            case CODING_TASK -> codingTaskRepository.findByItemId(item.getId()).ifPresent(t -> {
                content.put("problemStatement", t.getProblemStatement());
                content.put("starterCode", t.getStarterCode());
                content.put("expectedOutput", t.getExpectedOutput());
            });
        }
        ItemDetailResponse response = ItemDetailResponse.builder()
                .id(item.getId())
                .title(item.getTitle())
                .itemType(item.getItemType().name())
                .sortOrder(item.getSortOrder())
                .status(item.getStatus().name())
                .content(content)
                .build();

        if (item.getStatus() == PublishStatus.NEEDS_REVISION) {
            reviewLogRepository.findTopByItemIdOrderByCreatedAtDesc(item.getId())
                    .ifPresent(log -> response.setRevisionNote(log.getFeedbackComments()));
        }

        return response;
    }

    private SectionItemResponse toSectionItemResponse(SectionItem item) {
        return SectionItemResponse.builder()
                .id(item.getId())
                .title(item.getTitle())
                .itemType(item.getItemType().name())
                .sortOrder(item.getSortOrder())
                .status(item.getStatus().name())
                .build();
    }

    // -------------------------------------------------------------------------
    // Media asset validation
    // -------------------------------------------------------------------------

    /**
     * Loads and validates a media asset for linking to a course item.
     *
     * Accepts assets in UPLOADED, PROCESSING, or READY status so instructors
     * can attach a video before transcoding finishes. Rejects UPLOADING (parts
     * still in flight) and FAILED (terminal error).
     */
    private MediaAsset validateMediaForLinking(UUID mediaAssetPublicId, UUID courseId) {
        if (mediaAssetPublicId == null) {
            throw new BadRequestException("mediaAssetPublicId is required for this item type");
        }

        MediaAsset asset = mediaAssetRepository.findByPublicIdAndIsDeletedFalse(mediaAssetPublicId)
                .orElseThrow(() -> new ResourceNotFoundException("Media asset not found"));

        if (!asset.getCourseId().equals(courseId)) {
            // Do not reveal the asset exists in another course
            throw new ResourceNotFoundException("Media asset not found");
        }

        UploadStatus status = asset.getUploadStatus();

        if (status == UploadStatus.UPLOADING) {
            throw new BadRequestException("Media asset is still uploading — complete the upload before linking");
        }
        if (status == UploadStatus.FAILED) {
            throw new BadRequestException("Media asset upload failed — please re-upload the file");
        }
        // UPLOADED, PROCESSING, READY are all acceptable; s3Key will be backfilled when READY

        log.debug("Media asset publicId={} validated for linking, status={}", mediaAssetPublicId, status);
        return asset;
    }
}
