package com.fuzentrix.backend.service.student;

import com.fuzentrix.backend.dto.response.student.ExploreCourseOutlineResponse;
import com.fuzentrix.backend.dto.response.student.ExploreCourseSummaryResponse;
import com.fuzentrix.backend.dto.response.student.ExploreOutlineItemResponse;
import com.fuzentrix.backend.dto.response.student.ExploreOutlineSectionResponse;
import com.fuzentrix.backend.dto.response.student.ResourceAccessResponse;
import com.fuzentrix.backend.dto.response.student.StudentStreamUrlResponse;
import com.fuzentrix.backend.entity.Course;
import com.fuzentrix.backend.entity.CourseSection;
import com.fuzentrix.backend.entity.Enrollment;
import com.fuzentrix.backend.entity.SectionItem;
import com.fuzentrix.backend.entity.UserProfile;
import com.fuzentrix.backend.enums.EnrollmentStatus;
import com.fuzentrix.backend.enums.ItemType;
import com.fuzentrix.backend.enums.LockReason;
import com.fuzentrix.backend.enums.PublishStatus;
import com.fuzentrix.backend.exception.ForbiddenException;
import com.fuzentrix.backend.exception.ResourceNotFoundException;
import com.fuzentrix.backend.repository.CourseRepository;
import com.fuzentrix.backend.repository.EnrollmentRepository;
import com.fuzentrix.backend.repository.SectionItemRepository;
import com.fuzentrix.backend.service.S3StorageService;
import com.fuzentrix.backend.service.admin.ContentPreviewHelper;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class StudentExploreCourseService {

    private static final List<EnrollmentStatus> ACTIVE_STATUSES =
            List.of(EnrollmentStatus.ACTIVE, EnrollmentStatus.COMPLETED);
    private static final Set<ItemType> EXPLORE_PREVIEW_TYPES =
            Set.of(ItemType.VIDEO, ItemType.RESOURCE);
    private static final int DEFAULT_PAGE = 0;
    private static final int DEFAULT_SIZE = 24;

    private final CourseRepository courseRepository;
    private final EnrollmentRepository enrollmentRepository;
    private final SectionItemRepository itemRepository;
    private final S3StorageService storageService;
    private final ContentPreviewHelper contentPreviewHelper;

    @Transactional(readOnly = true)
    public List<ExploreCourseSummaryResponse> listExploreCourses(UUID userId, String search, Integer page, Integer size) {
        int pageNum = page != null && page >= 0 ? page : DEFAULT_PAGE;
        int pageSize = size != null && size > 0 ? size : DEFAULT_SIZE;
        Pageable pageable = PageRequest.of(pageNum, pageSize, Sort.by("createdAt").descending());

        String searchParam = (search != null && !search.isBlank()) ? search.trim() : null;

        OffsetDateTime now = OffsetDateTime.now();
        Page<Course> courses = courseRepository.findPublishedCoursesNotEnrolledByUser(
                userId, PublishStatus.PUBLISHED, searchParam, ACTIVE_STATUSES, pageable);

        return courses.stream().map(course -> {
            long totalItems = itemRepository.countCompletablePublishedItemsByCourseId(
                    course.getId(), PublishStatus.PUBLISHED, ItemType.CODING_TASK);
            long previewItems = itemRepository.countPreviewEnabledByCourseId(
                    course.getId(), PublishStatus.PUBLISHED, EXPLORE_PREVIEW_TYPES, now);
            String thumbnailUrl = resolveThumbnail(course.getThumbnailImgKey());
            String authorName = resolveAuthorName(course);
            return ExploreCourseSummaryResponse.builder()
                    .courseId(course.getId())
                    .title(course.getTitle())
                    .description(course.getDescription())
                    .thumbnailUrl(thumbnailUrl)
                    .authorName(authorName)
                    .totalItemsCount(totalItems)
                    .previewItemsCount(previewItems)
                    .build();
        }).toList();
    }

    @Transactional(readOnly = true)
    public ExploreCourseOutlineResponse getExploreCourseOutline(UUID courseId, UUID userId) {
        Course course = courseRepository.findByIdAndIsDeletedFalse(courseId)
                .filter(c -> c.getStatus() == PublishStatus.PUBLISHED)
                .orElseThrow(() -> new ResourceNotFoundException("Course not found"));

        Optional<Enrollment> enrollmentOpt = enrollmentRepository.findByUserIdAndCourseId(userId, courseId);
        if (enrollmentOpt.isPresent() && ACTIVE_STATUSES.contains(enrollmentOpt.get().getStatus())) {
            throw new ForbiddenException("You are enrolled in this course. Use the regular course player.");
        }

        List<SectionItem> items = itemRepository.findAvailablePublishedItemsForCourse(
                courseId, PublishStatus.PUBLISHED, OffsetDateTime.now());

        Map<Long, List<SectionItem>> bySectionId = new LinkedHashMap<>();
        Map<Long, CourseSection> sections = new LinkedHashMap<>();
        for (SectionItem item : items) {
            CourseSection section = item.getSection();
            bySectionId.computeIfAbsent(section.getId(), k -> new ArrayList<>()).add(item);
            sections.putIfAbsent(section.getId(), section);
        }

        List<ExploreOutlineSectionResponse> sectionResponses = sections.values().stream()
                .map(section -> {
                    List<ExploreOutlineItemResponse> itemResponses = bySectionId
                            .getOrDefault(section.getId(), List.of())
                            .stream()
                            .map(this::toExploreItemResponse)
                            .toList();
                    return ExploreOutlineSectionResponse.builder()
                            .sectionId(section.getId())
                            .title(section.getTitle())
                            .description(section.getDescription())
                            .sortOrder(section.getSortOrder())
                            .items(itemResponses)
                            .build();
                })
                .toList();

        return ExploreCourseOutlineResponse.builder()
                .courseId(course.getId())
                .title(course.getTitle())
                .description(course.getDescription())
                .thumbnailUrl(resolveThumbnail(course.getThumbnailImgKey()))
                .unlockStrategy(course.getUnlockStrategy().name())
                .sections(sectionResponses)
                .build();
    }

    @Transactional(readOnly = true)
    public StudentStreamUrlResponse getExploreStreamUrl(UUID courseId, Long itemId, UUID userId) {
        SectionItem item = requirePreviewableItem(courseId, itemId, userId, ItemType.VIDEO);
        ContentPreviewHelper.VideoPreviewResult preview = contentPreviewHelper.buildVideoPreview(item);
        if (preview.manifestUrl() == null) {
            throw new ResourceNotFoundException("Video is not yet ready for streaming");
        }
        return StudentStreamUrlResponse.builder()
                .manifestUrl(preview.manifestUrl())
                .token(preview.token())
                .expiry(preview.expiry())
                .build();
    }

    @Transactional(readOnly = true)
    public ResourceAccessResponse getExploreResourceAccess(UUID courseId, Long itemId, UUID userId) {
        SectionItem item = requirePreviewableItem(courseId, itemId, userId, ItemType.RESOURCE);
        ContentPreviewHelper.ResourcePreviewResult preview = contentPreviewHelper.buildResourcePreview(item);
        return ResourceAccessResponse.builder()
                .resourceUrl(preview.resourceUrl())
                .resourceType(preview.resourceType())
                .expiresAt(preview.expiresAt())
                .build();
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private SectionItem requirePreviewableItem(UUID courseId, Long itemId, UUID userId, ItemType requiredType) {
        Course course = courseRepository.findByIdAndIsDeletedFalse(courseId)
                .filter(c -> c.getStatus() == PublishStatus.PUBLISHED)
                .orElseThrow(() -> new ResourceNotFoundException("Course not found"));

        Optional<Enrollment> enrollmentOpt = enrollmentRepository.findByUserIdAndCourseId(userId, courseId);
        if (enrollmentOpt.isPresent() && ACTIVE_STATUSES.contains(enrollmentOpt.get().getStatus())) {
            throw new ForbiddenException("You are enrolled in this course. Use the regular course player.");
        }

        SectionItem item = itemRepository.findExploreVisiblePublishedItem(
                        courseId, itemId, PublishStatus.PUBLISHED, OffsetDateTime.now())
                .orElseThrow(() -> new ResourceNotFoundException("Item not found"));

        if (item.getItemType() != requiredType) {
            throw new com.fuzentrix.backend.exception.BadRequestException(
                    "This endpoint is only available for " + requiredType.name() + " items");
        }
        if (!Boolean.TRUE.equals(item.getPreviewEnabled())) {
            throw new ForbiddenException("This item is not available for preview. Enroll to access it.");
        }
        return item;
    }

    private ExploreOutlineItemResponse toExploreItemResponse(SectionItem item) {
        LockReason lockReason = resolveExploreLockReason(item);
        return ExploreOutlineItemResponse.builder()
                .itemId(item.getId())
                .title(item.getTitle())
                .itemType(item.getItemType().name())
                .sortOrder(item.getSortOrder())
                .locked(lockReason != LockReason.NONE)
                .lockReason(lockReason.name())
                .previewEnabled(isExplorePreviewSupported(item.getItemType())
                        && Boolean.TRUE.equals(item.getPreviewEnabled()))
                .durationSeconds(item.getVideoContent() != null ? item.getVideoContent().getDurationSeconds() : null)
                .resourceType(item.getResourceContent() != null && item.getResourceContent().getResourceType() != null
                        ? item.getResourceContent().getResourceType().name() : null)
                .build();
    }

    private LockReason resolveExploreLockReason(SectionItem item) {
        if (item.getItemType() == ItemType.QUIZ || item.getItemType() == ItemType.CODING_TASK) {
            return LockReason.PREVIEW_LOCKED;
        }
        return Boolean.TRUE.equals(item.getPreviewEnabled())
                ? LockReason.NONE
                : LockReason.PREVIEW_LOCKED;
    }

    private boolean isExplorePreviewSupported(ItemType itemType) {
        return EXPLORE_PREVIEW_TYPES.contains(itemType);
    }

    private String resolveThumbnail(String thumbnailImgKey) {
        return thumbnailImgKey != null ? storageService.getPresignedUrl(thumbnailImgKey) : null;
    }

    private String resolveAuthorName(Course course) {
        if (course.getAuthor() == null) return null;
        UserProfile profile = course.getAuthor().getUserProfile();
        return profile != null ? profile.getFullName() : course.getAuthor().getEmail();
    }
}
