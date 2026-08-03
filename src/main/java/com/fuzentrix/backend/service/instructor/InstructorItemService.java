package com.fuzentrix.backend.service.instructor;

import com.fuzentrix.backend.dto.request.CreateItemRequest;
import com.fuzentrix.backend.dto.request.UpdateItemRequest;
import com.fuzentrix.backend.dto.response.ItemDetailResponse;
import com.fuzentrix.backend.dto.response.SectionItemResponse;
import com.fuzentrix.backend.entity.*;
import com.fuzentrix.backend.enums.ContentReleaseTrack;
import com.fuzentrix.backend.enums.ItemType;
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
    private final UserRepository userRepository;

    @Transactional
    public SectionItemResponse createItem(UUID courseId, Long sectionId, CreateItemRequest req, UUID userId) {
        authHelper.loadAndAuthorize(courseId, userId);
        CourseSection section = resourceValidator.validateSection(sectionId, courseId);

        ContentReleaseTrack track = req.getContentReleaseTrack() != null
                ? req.getContentReleaseTrack()
                : ContentReleaseTrack.DIRECT;

        if (track != ContentReleaseTrack.DIRECT && track != ContentReleaseTrack.SCHEDULED) {
            throw new BadRequestException("contentReleaseTrack must be DIRECT or SCHEDULED at creation");
        }

        if (req.getAvailableAt() != null && req.getAvailableAt().isBefore(OffsetDateTime.now())) {
            throw new BadRequestException("availableAt must be a future date");
        }

        if (req.getAvailableAt() != null && track == ContentReleaseTrack.DIRECT) {
            throw new BadRequestException("Cannot set a release date on DIRECT track items");
        }

        int sortOrder = itemRepository.findMaxSortOrderBySectionId(sectionId) + 1;

        SectionItem item = SectionItem.builder()
                .section(section)
                .title(req.getTitle())
                .itemType(req.getItemType())
                .sortOrder(sortOrder)
                .status(PublishStatus.DRAFT)
                .contentReleaseTrack(track)
                .availableAt(req.getAvailableAt())
                .build();
        item.setCreatedBy(userId);
        item.setUpdatedBy(userId);
        SectionItem savedItem = itemRepository.save(item);

        log.debug("Created section item id={} type={} track={} in course={}",
                savedItem.getId(), req.getItemType(), track, courseId);
        createContentForItem(savedItem, req, courseId);

        return toSectionItemResponse(savedItem);
    }

    @Transactional(readOnly = true)
    public List<SectionItemResponse> listItems(UUID courseId, Long sectionId, UUID userId) {
        authHelper.loadAndAuthorize(courseId, userId);
        resourceValidator.validateSection(sectionId, courseId);
        List<SectionItem> items = itemRepository.findBySectionIdAndIsDeletedFalseOrderBySortOrderAsc(sectionId);
        Map<UUID, User> userMap = fetchUsersMap(items);
        return items.stream().map(item -> toSectionItemResponse(item, userMap)).toList();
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

        // previewEnabled is a metadata-only toggle. PUBLISHED items bypass the mutability
        // guard for this field so instructors can enable/disable preview without unpublishing.
        if (req.getPreviewEnabled() != null) {
            if (!supportsStudentPreview(item)) {
                throw new BadRequestException("Preview is only supported for VIDEO and RESOURCE items");
            }
            item.setPreviewEnabled(req.getPreviewEnabled());
            if (item.getStatus() == PublishStatus.PUBLISHED) {
                return toSectionItemResponse(itemRepository.save(item));
            }
        }

        contentGuard.assertItemMutable(item);

        ContentReleaseTrack track = item.getContentReleaseTrack();
        boolean isAnnounced = track == ContentReleaseTrack.ANNOUNCED;

        if (isAnnounced) {
            boolean titleChanging = req.getTitle() != null && !req.getTitle().equals(item.getTitle());
            boolean dateChanging = (req.getAvailableAt() != null && !req.getAvailableAt().equals(item.getAvailableAt()))
                    || req.isClearAvailableAt();
            if (titleChanging || dateChanging) {
                throw new BadRequestException(
                        "Title and scheduled date are frozen after announcement approval. Contact admin to make changes.");
            }
        }

        if (req.getContentReleaseTrack() != null) {
            if (item.getStatus() != PublishStatus.DRAFT) {
                throw new BadRequestException("Track can only be changed while the item is in DRAFT");
            }
            if (item.getContentReleaseTrack() == ContentReleaseTrack.ANNOUNCED) {
                throw new BadRequestException("Cannot change the track of an announced item");
            }
            if (req.getContentReleaseTrack() != ContentReleaseTrack.DIRECT && req.getContentReleaseTrack() != ContentReleaseTrack.SCHEDULED) {
                throw new BadRequestException("Track can only be set to DIRECT or SCHEDULED");
            }
            if (req.getContentReleaseTrack() == ContentReleaseTrack.DIRECT) {
                item.setAvailableAt(null);
            }
            item.setContentReleaseTrack(req.getContentReleaseTrack());
        }

        if (req.getAvailableAt() != null && item.getContentReleaseTrack() == ContentReleaseTrack.DIRECT) {
            throw new BadRequestException("Cannot set a release date on DIRECT track items");
        }

        item.setTitle(req.getTitle());
        if (req.isClearAvailableAt()) {
            item.setAvailableAt(null);
        } else if (req.getAvailableAt() != null) {
            if (req.getAvailableAt().isBefore(OffsetDateTime.now())) {
                throw new BadRequestException("availableAt must be a future date");
            }
            item.setAvailableAt(req.getAvailableAt());
        }
        item.setUpdatedBy(userId);
        itemRepository.save(item);

        updateContentForItem(item, req, courseId);

        return toSectionItemResponse(item);
    }

    @Transactional
    public void deleteItem(UUID courseId, Long itemId, UUID userId) {
        authHelper.loadAndAuthorize(courseId, userId);
        SectionItem item = resourceValidator.validateItem(itemId, courseId);

        ContentReleaseTrack track = item.getContentReleaseTrack();
        if (track == ContentReleaseTrack.ANNOUNCED) {
            throw new BadRequestException(
                    "Cannot delete an announced item. Admin must retract the announcement first.");
        }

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

        switch (action.toUpperCase()) {
            case "SUBMIT_FOR_REVIEW" -> {
                if (item.getStatus() != PublishStatus.DRAFT && item.getStatus() != PublishStatus.NEEDS_REVISION) {
                    throw new BadRequestException(
                            "Cannot submit for review from status: " + item.getStatus() + ". Required: DRAFT or NEEDS_REVISION");
                }
                ContentReleaseTrack track = item.getContentReleaseTrack();
                if (track == ContentReleaseTrack.DIRECT || track == ContentReleaseTrack.ANNOUNCED) {
                    assertContentComplete(item);
                } else {
                    throw new BadRequestException(
                            "Cannot submit for review from track: " + track
                            + ". Use SUBMIT_FOR_ANNOUNCEMENT for SCHEDULED items.");
                }
                item.setStatus(PublishStatus.IN_REVIEW);
            }
            case "SUBMIT_FOR_ANNOUNCEMENT" -> {
                if (item.getStatus() != PublishStatus.DRAFT && item.getStatus() != PublishStatus.NEEDS_REVISION) {
                    throw new BadRequestException(
                            "Cannot submit for announcement from status: " + item.getStatus() + ". Required: DRAFT or NEEDS_REVISION");
                }
                if (item.getContentReleaseTrack() != ContentReleaseTrack.SCHEDULED) {
                    throw new BadRequestException(
                            "Cannot submit for announcement from track: " + item.getContentReleaseTrack()
                            + ". Only SCHEDULED items can be submitted for announcement.");
                }
                if (item.getAvailableAt() != null && item.getAvailableAt().isBefore(OffsetDateTime.now())) {
                    throw new BadRequestException(
                            "The scheduled date is in the past. Update it before submitting for announcement.");
                }
                item.setContentReleaseTrack(ContentReleaseTrack.PENDING_ANNOUNCEMENT);
                item.setStatus(PublishStatus.IN_REVIEW);
            }
            case "WITHDRAW" -> {
                if (item.getStatus() != PublishStatus.IN_REVIEW) {
                    throw new BadRequestException(
                            "Cannot withdraw from status: " + item.getStatus() + ". Required: IN_REVIEW");
                }
                ContentReleaseTrack track = item.getContentReleaseTrack();
                if (track == ContentReleaseTrack.PENDING_ANNOUNCEMENT) {
                    item.setContentReleaseTrack(ContentReleaseTrack.SCHEDULED);
                } else if (track != ContentReleaseTrack.DIRECT && track != ContentReleaseTrack.ANNOUNCED) {
                    throw new BadRequestException("Cannot withdraw from track: " + track);
                }
                item.setStatus(PublishStatus.DRAFT);
            }
            default -> throw new BadRequestException(
                    "Unknown action: " + action
                    + ". Allowed: SUBMIT_FOR_REVIEW, SUBMIT_FOR_ANNOUNCEMENT, WITHDRAW");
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

        List<SectionItem> savedItems = itemRepository.saveAll(reordered);
        Map<UUID, User> userMap = fetchUsersMap(savedItems);
        return savedItems.stream().map(item -> toSectionItemResponse(item, userMap)).toList();
    }

    // -------------------------------------------------------------------------
    // Content creation / update helpers
    // -------------------------------------------------------------------------

    private void createContentForItem(SectionItem item, CreateItemRequest req, UUID courseId) {
        switch (item.getItemType()) {
            case VIDEO -> {
                if (req.getMediaAssetPublicId() == null) return; // content optional at creation
                MediaAsset asset = validateMediaForLinking(req.getMediaAssetPublicId(), courseId);
                videoContentRepository.save(VideoContent.builder()
                        .item(item)
                        .mediaAssetId(asset.getId())
                        .s3Key(asset.getUploadStatus() == UploadStatus.READY ? asset.getS3Key() : null)
                        .build());
                log.info("Linked video item id={} to mediaAsset publicId={} status={}",
                        item.getId(), asset.getPublicId(), asset.getUploadStatus());
            }
            case RESOURCE -> {
                if (req.getMediaAssetPublicId() == null && req.getFileUrl() == null) return; // content optional at creation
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
                            .orElseGet(() -> VideoContent.builder().item(item).build());
                    boolean videoReplaced = video.getId() != null
                            && !asset.getId().equals(video.getMediaAssetId());
                    video.setMediaAssetId(asset.getId());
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
                        .orElseGet(() -> ResourceContent.builder().item(item).build());
                if (req.getMediaAssetPublicId() != null) {
                    MediaAsset asset = validateMediaForLinking(req.getMediaAssetPublicId(), courseId);
                    resource.setFileUrl(asset.getS3Key());
                } else if (req.getFileUrl() != null) {
                    resource.setFileUrl(req.getFileUrl());
                }
                if (req.getResourceType() != null) {
                    resource.setResourceType(ResourceType.valueOf(req.getResourceType()));
                }
                if (resource.getFileUrl() != null) {
                    resourceContentRepository.save(resource);
                }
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
    // Guards
    // -------------------------------------------------------------------------

    private void assertContentComplete(SectionItem item) {
        switch (item.getItemType()) {
            case VIDEO -> {
                boolean hasContent = videoContentRepository.findByItemId(item.getId())
                        .map(vc -> vc.getMediaAssetId() != null)
                        .orElse(false);
                if (!hasContent) {
                    throw new BadRequestException("Video must be attached before submitting for review");
                }
            }
            case RESOURCE -> {
                boolean hasContent = resourceContentRepository.findByItemId(item.getId())
                        .map(rc -> rc.getFileUrl() != null)
                        .orElse(false);
                if (!hasContent) {
                    throw new BadRequestException("Resource file must be attached before submitting for review");
                }
            }
            default -> {} // QUIZ and CODING_TASK always have their content record
        }
    }

    // -------------------------------------------------------------------------
    // Response mappers
    // -------------------------------------------------------------------------

    private ItemDetailResponse toItemDetailResponse(SectionItem item) {
        Map<UUID, User> userMap = fetchUsersMap(List.of(item));
        User creator = item.getCreatedBy() != null ? userMap.get(item.getCreatedBy()) : null;
        User editor = item.getUpdatedBy() != null ? userMap.get(item.getUpdatedBy()) : null;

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
                .contentReleaseTrack(item.getContentReleaseTrack().name())
                .availableAt(item.getAvailableAt() != null ? item.getAvailableAt() : (item.getStatus() == PublishStatus.PUBLISHED && item.getContentReleaseTrack() == ContentReleaseTrack.DIRECT ? item.getUpdatedAt() : null))
                .previewEnabled(item.getPreviewEnabled())
                .createdById(item.getCreatedBy())
                .createdByName(getUserFullName(creator))
                .createdByEmail(getUserEmail(creator))
                .createdAt(item.getCreatedAt())
                .updatedById(item.getUpdatedBy())
                .updatedByName(getUserFullName(editor))
                .updatedByEmail(getUserEmail(editor))
                .updatedAt(item.getUpdatedAt())
                .content(content)
                .build();

        if (item.getStatus() == PublishStatus.NEEDS_REVISION) {
            reviewLogRepository.findTopByItemIdOrderByCreatedAtDesc(item.getId())
                    .ifPresent(entry -> response.setRevisionNote(entry.getFeedbackComments()));
        }

        return response;
    }

    private SectionItemResponse toSectionItemResponse(SectionItem item) {
        return toSectionItemResponse(item, fetchUsersMap(List.of(item)));
    }

    private SectionItemResponse toSectionItemResponse(SectionItem item, Map<UUID, User> userMap) {
        User creator = item.getCreatedBy() != null ? userMap.get(item.getCreatedBy()) : null;
        User editor = item.getUpdatedBy() != null ? userMap.get(item.getUpdatedBy()) : null;

        return SectionItemResponse.builder()
                .id(item.getId())
                .title(item.getTitle())
                .itemType(item.getItemType().name())
                .sortOrder(item.getSortOrder())
                .status(item.getStatus().name())
                .contentReleaseTrack(item.getContentReleaseTrack().name())
                .availableAt(item.getAvailableAt() != null ? item.getAvailableAt() : (item.getStatus() == PublishStatus.PUBLISHED && item.getContentReleaseTrack() == ContentReleaseTrack.DIRECT ? item.getUpdatedAt() : null))
                .previewEnabled(item.getPreviewEnabled())
                .createdById(item.getCreatedBy())
                .createdByName(getUserFullName(creator))
                .createdByEmail(getUserEmail(creator))
                .createdAt(item.getCreatedAt())
                .updatedById(item.getUpdatedBy())
                .updatedByName(getUserFullName(editor))
                .updatedByEmail(getUserEmail(editor))
                .updatedAt(item.getUpdatedAt())
                .build();
    }

    private Map<UUID, User> fetchUsersMap(Collection<SectionItem> items) {
        Set<UUID> userIds = new HashSet<>();
        for (SectionItem item : items) {
            if (item.getCreatedBy() != null) userIds.add(item.getCreatedBy());
            if (item.getUpdatedBy() != null) userIds.add(item.getUpdatedBy());
        }
        if (userIds.isEmpty()) {
            return Collections.emptyMap();
        }
        List<User> users = userRepository.findAllByIdsWithProfile(userIds);
        Map<UUID, User> map = new HashMap<>();
        for (User user : users) {
            map.put(user.getId(), user);
        }
        return map;
    }

    private String getUserFullName(User user) {
        if (user == null) return null;
        if (user.getUserProfile() != null && user.getUserProfile().getFullName() != null) {
            return user.getUserProfile().getFullName();
        }
        return user.getEmail();
    }

    private String getUserEmail(User user) {
        return user != null ? user.getEmail() : null;
    }

    private boolean supportsStudentPreview(SectionItem item) {
        return item.getItemType() == ItemType.VIDEO || item.getItemType() == ItemType.RESOURCE;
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
            throw new ResourceNotFoundException("Media asset not found");
        }

        UploadStatus status = asset.getUploadStatus();

        if (status == UploadStatus.UPLOADING) {
            throw new BadRequestException("Media asset is still uploading — complete the upload before linking");
        }
        if (status == UploadStatus.FAILED) {
            throw new BadRequestException("Media asset upload failed — please re-upload the file");
        }

        log.debug("Media asset publicId={} validated for linking, status={}", mediaAssetPublicId, status);
        return asset;
    }
}
