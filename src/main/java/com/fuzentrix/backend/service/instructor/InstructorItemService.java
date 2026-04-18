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
import java.time.OffsetDateTime;
import com.fuzentrix.backend.repository.*;
import com.fuzentrix.backend.security.CourseAuthorizationHelper;
import com.fuzentrix.backend.security.ResourceOwnershipValidator;
import com.fuzentrix.backend.service.CourseContentGuard;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
@RequiredArgsConstructor
public class InstructorItemService {

    private final SectionItemRepository itemRepository;
    private final VideoContentRepository videoContentRepository;
    private final ResourceContentRepository resourceContentRepository;
    private final QuizRepository quizRepository;
    private final CodingTaskRepository codingTaskRepository;
    private final MediaAssetRepository mediaAssetRepository;
    private final CourseAuthorizationHelper authHelper;
    private final ResourceOwnershipValidator resourceValidator;
    private final CourseContentGuard contentGuard;

    @Transactional
    public SectionItemResponse createItem(UUID courseId, Long sectionId, CreateItemRequest req, UUID userId) {
        Course course = authHelper.authorizeCourseAccess(courseId, userId, "ITEM_MANAGE");
        CourseSection section = resourceValidator.validateSection(sectionId, courseId);
        contentGuard.assertMutationAllowed(course);
        contentGuard.assertSectionMutable(course, section);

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

        createContentForItem(savedItem, req, courseId);

        return toSectionItemResponse(savedItem);
    }

    @Transactional(readOnly = true)
    public List<SectionItemResponse> listItems(UUID courseId, Long sectionId, UUID userId) {
        authHelper.authorizeCourseAccess(courseId, userId, "ITEM_MANAGE");
        resourceValidator.validateSection(sectionId, courseId);
        return itemRepository.findBySectionIdAndIsDeletedFalseOrderBySortOrderAsc(sectionId)
                .stream().map(this::toSectionItemResponse).toList();
    }

    @Transactional(readOnly = true)
    public ItemDetailResponse getItem(UUID courseId, Long itemId, UUID userId) {
        authHelper.authorizeCourseAccess(courseId, userId, "ITEM_MANAGE");
        SectionItem item = resourceValidator.validateItem(itemId, courseId);
        return toItemDetailResponse(item);
    }

    @Transactional
    public SectionItemResponse updateItem(UUID courseId, Long itemId, UpdateItemRequest req, UUID userId) {
        Course course = authHelper.authorizeCourseAccess(courseId, userId, "ITEM_MANAGE");
        SectionItem item = resourceValidator.validateItem(itemId, courseId);
        contentGuard.assertMutationAllowed(course);
        contentGuard.assertSectionMutable(course, item.getSection());

        item.setTitle(req.getTitle());
        item.setUpdatedBy(userId);
        itemRepository.save(item);

        updateContentForItem(item, req, courseId);

        return toSectionItemResponse(item);
    }

    @Transactional
    public void deleteItem(UUID courseId, Long itemId, UUID userId) {
        Course course = authHelper.authorizeCourseAccess(courseId, userId, "ITEM_MANAGE");
        SectionItem item = resourceValidator.validateItem(itemId, courseId);
        contentGuard.assertMutationAllowed(course);
        contentGuard.assertSectionMutable(course, item.getSection());

        item.setIsDeleted(true);
        item.setUpdatedBy(userId);
        item.setDeletedAt(OffsetDateTime.now());
        item.setDeletedBy(userId);
        itemRepository.save(item);
    }

    @Transactional
    public List<SectionItemResponse> reorderItems(UUID courseId, Long sectionId, List<Long> itemIds, UUID userId) {
        Course course = authHelper.authorizeCourseAccess(courseId, userId, "ITEM_MANAGE");
        resourceValidator.validateSection(sectionId, courseId);
        contentGuard.assertMutationAllowed(course);

        if (course.getStatus() == PublishStatus.PUBLISHED) {
            throw new IllegalStateException("Cannot reorder items on a published course");
        }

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

    // ── Private helpers ─────────────────────────────────────────────────────────

    private void createContentForItem(SectionItem item, CreateItemRequest req, UUID courseId) {
        switch (item.getItemType()) {
            case VIDEO -> {
                MediaAsset asset = validateMediaForLinking(req.getMediaAssetId(), courseId);
                videoContentRepository.save(VideoContent.builder()
                        .item(item)
                        .s3Key(asset.getS3Key())
                        .build());
            }
            case RESOURCE -> {
                String fileUrl;
                ResourceType resourceType = req.getResourceType() != null
                        ? ResourceType.valueOf(req.getResourceType())
                        : null;
                if (req.getMediaAssetId() != null) {
                    MediaAsset asset = validateMediaForLinking(req.getMediaAssetId(), courseId);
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
                if (req.getMediaAssetId() != null) {
                    MediaAsset asset = validateMediaForLinking(req.getMediaAssetId(), courseId);
                    VideoContent video = videoContentRepository.findByItemId(item.getId())
                            .orElseThrow(() -> new ResourceNotFoundException("Video content not found"));
                    video.setS3Key(asset.getS3Key());
                    videoContentRepository.save(video);
                }
            }
            case RESOURCE -> {
                ResourceContent resource = resourceContentRepository.findByItemId(item.getId())
                        .orElseThrow(() -> new ResourceNotFoundException("Resource content not found"));
                if (req.getMediaAssetId() != null) {
                    MediaAsset asset = validateMediaForLinking(req.getMediaAssetId(), courseId);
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

    private ItemDetailResponse toItemDetailResponse(SectionItem item) {
        Map<String, Object> content = new LinkedHashMap<>();
        switch (item.getItemType()) {
            case VIDEO -> videoContentRepository.findByItemId(item.getId()).ifPresent(v -> {
                content.put("s3Key", v.getS3Key());
                content.put("durationSeconds", v.getDurationSeconds());
            });
            case RESOURCE -> resourceContentRepository.findByItemId(item.getId()).ifPresent(r -> {
                content.put("fileUrl", r.getFileUrl());
                content.put("resourceType", r.getResourceType() != null ? r.getResourceType().name() : null);
            });
            case QUIZ -> quizRepository.findByItemId(item.getId()).ifPresent(q -> {
                content.put("passingScorePercentage", q.getPassingScorePercentage());
                content.put("maxAttempts", q.getMaxAttempts());
            });
            case CODING_TASK -> codingTaskRepository.findByItemId(item.getId()).ifPresent(t -> {
                content.put("problemStatement", t.getProblemStatement());
                content.put("starterCode", t.getStarterCode());
                content.put("expectedOutput", t.getExpectedOutput());
            });
        }
        return ItemDetailResponse.builder()
                .id(item.getId())
                .title(item.getTitle())
                .itemType(item.getItemType().name())
                .sortOrder(item.getSortOrder())
                .status(item.getStatus().name())
                .content(content)
                .build();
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

    private MediaAsset validateMediaForLinking(Long mediaAssetId, UUID courseId) {
        MediaAsset asset = mediaAssetRepository.findByIdAndIsDeletedFalse(mediaAssetId)
                .orElseThrow(() -> new ResourceNotFoundException("Media asset not found"));

        if (!asset.getCourseId().equals(courseId)) {
            throw new ResourceNotFoundException("Media asset not found");
        }

        if (asset.getUploadStatus() == UploadStatus.FAILED) {
            throw new BadRequestException("Media asset upload failed — please re-upload the file");
        }
        if (asset.getUploadStatus() != UploadStatus.SUCCESS) {
            throw new BadRequestException("Media asset upload is still processing — try again shortly");
        }

        return asset;
    }
}
