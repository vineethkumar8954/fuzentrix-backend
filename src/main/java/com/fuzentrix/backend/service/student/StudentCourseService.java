package com.fuzentrix.backend.service.student;

import com.fuzentrix.backend.dto.response.student.*;
import com.fuzentrix.backend.entity.*;
import com.fuzentrix.backend.enums.*;
import com.fuzentrix.backend.exception.ResourceNotFoundException;
import com.fuzentrix.backend.exception.UnauthorizedException;
import com.fuzentrix.backend.repository.CourseRepository;
import com.fuzentrix.backend.repository.EnrollmentRepository;
import com.fuzentrix.backend.repository.ResourceContentRepository;
import com.fuzentrix.backend.repository.SectionItemRepository;
import com.fuzentrix.backend.repository.StudentProgressRepository;
import com.fuzentrix.backend.repository.VideoContentRepository;
import com.fuzentrix.backend.service.S3StorageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class StudentCourseService {

    private final EnrollmentRepository enrollmentRepository;
    private final CourseRepository courseRepository;
    private final SectionItemRepository itemRepository;
    private final StudentProgressRepository progressRepository;
    private final VideoContentRepository videoContentRepository;
    private final ResourceContentRepository resourceContentRepository;
    private final S3StorageService storageService;
    private final ProgressRecalculationService progressRecalcService;

    // ---------------------------------------------------------------
    // GET /api/v1/student/courses
    // ---------------------------------------------------------------
    @Transactional(readOnly = true)
    public List<EnrolledCourseResponse> listEnrolledCourses(UUID userId, String search, Integer page, Integer size) {
        if (search != null && !search.isBlank()) {
            return enrollmentRepository.searchActiveEnrollments(userId, search.trim())
                    .stream()
                    .map(this::toEnrolledCourseResponse)
                    .collect(Collectors.toList());
        }

        Pageable pageable = (page != null && size != null)
                ? PageRequest.of(page, size, Sort.by("enrolledAt").descending())
                : Pageable.unpaged();

        return enrollmentRepository.findActiveEnrollmentsWithCourse(
                        userId, EnrollmentStatus.REVOKED, PublishStatus.PUBLISHED, pageable)
                .getContent().stream()
                .map(this::toEnrolledCourseResponse)
                .collect(Collectors.toList());
    }

    // ---------------------------------------------------------------
    // GET /api/v1/student/courses/{courseId}
    // ---------------------------------------------------------------
    @Transactional
    public CourseOutlineResponse getCourseOutline(UUID courseId, UUID userId) {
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

        List<SectionItem> allItems = itemRepository.findPublishedItemsWithSectionForCourse(courseId, PublishStatus.PUBLISHED);

        Map<Long, StudentProgress> progressMap = progressRepository
                .findAllByEnrollmentId(enrollment.getId())
                .stream()
                .collect(Collectors.toMap(sp -> sp.getItem().getId(), sp -> sp));

        int total = (int) allItems.stream()
                .filter(si -> si.getItemType() != ItemType.CODING_TASK)
                .count();

        // Lazy recalculation — recount from published items only, excluding orphaned progress rows
        long freshCompleted = allItems.stream()
                .filter(si -> si.getItemType() != ItemType.CODING_TASK)
                .filter(si -> {
                    StudentProgress sp = progressMap.get(si.getId());
                    return sp != null && sp.getStatus() == ProgressStatus.COMPLETED;
                })
                .count();
        int freshPct = progressRecalcService.computePercentage((int) freshCompleted, total);
        if ((int) freshCompleted != enrollment.getCompletedItemsCount()
                || freshPct != enrollment.getCompletionPercentage()) {
            enrollment.setCompletedItemsCount((int) freshCompleted);
            enrollment.setCompletionPercentage(freshPct);
            enrollment.setProgressRecalculatedAt(java.time.OffsetDateTime.now());
            if (freshPct == 100 && enrollment.getCompletedAt() == null) {
                enrollment.setCompletedAt(java.time.OffsetDateTime.now());
                enrollment.setStatus(EnrollmentStatus.COMPLETED);
            }
            enrollmentRepository.save(enrollment);
        }

        int completionPercentage = freshPct;

        Map<Long, Boolean> unlockedMap = buildUnlockMap(enrollment, allItems, progressMap);

        Map<Long, List<SectionItem>> itemsBySection = allItems.stream()
                .collect(Collectors.groupingBy(si -> si.getSection().getId(),
                        LinkedHashMap::new, Collectors.toList()));

        List<CourseSection> sections = allItems.stream()
                .map(SectionItem::getSection)
                .distinct()
                .sorted(Comparator.comparingInt(CourseSection::getSortOrder))
                .collect(Collectors.toList());

        List<OutlineSectionResponse> sectionResponses = sections.stream()
                .map(section -> buildSectionResponse(
                        section,
                        itemsBySection.getOrDefault(section.getId(), List.of()),
                        progressMap,
                        unlockedMap))
                .collect(Collectors.toList());

        Long nextItemId = progressRecalcService.findNextItemId(enrollment, courseId);
        String thumbnailUrl = course.getThumbnailImgKey() != null
                ? storageService.getPresignedUrl(course.getThumbnailImgKey())
                : null;

        return CourseOutlineResponse.builder()
                .courseId(course.getId())
                .title(course.getTitle())
                .description(course.getDescription())
                .thumbnailUrl(thumbnailUrl)
                .enrollmentStatus(enrollment.getStatus())
                .completionPercentage(completionPercentage)
                .completedItemsCount(enrollment.getCompletedItemsCount())
                .totalItemsCount(total)
                .unlockStrategy(course.getUnlockStrategy())
                .nextItemId(nextItemId)
                .sections(sectionResponses)
                .build();
    }

    // ---------------------------------------------------------------
    // Private helpers
    // ---------------------------------------------------------------

    private EnrolledCourseResponse toEnrolledCourseResponse(Enrollment enrollment) {
        Course course = enrollment.getCourse();
        int total = itemRepository.countTotalCompletableItems(course.getId(), PublishStatus.PUBLISHED, ItemType.CODING_TASK);
        int percentage = progressRecalcService.computePercentage(enrollment.getCompletedItemsCount(), total);
        String thumbnailUrl = course.getThumbnailImgKey() != null
                ? storageService.getPresignedUrl(course.getThumbnailImgKey())
                : null;

        return EnrolledCourseResponse.builder()
                .enrollmentId(enrollment.getId())
                .courseId(course.getId())
                .title(course.getTitle())
                .description(course.getDescription())
                .thumbnailUrl(thumbnailUrl)
                .enrollmentStatus(enrollment.getStatus())
                .completionPercentage(percentage)
                .completedItemsCount(enrollment.getCompletedItemsCount())
                .totalItemsCount(total)
                .lastAccessedAt(enrollment.getLastAccessedAt())
                .build();
    }

    private Map<Long, Boolean> buildUnlockMap(
            Enrollment enrollment,
            List<SectionItem> orderedItems,
            Map<Long, StudentProgress> progressMap) {

        Map<Long, Boolean> unlocked = new LinkedHashMap<>();

        if (enrollment.getCourse().getUnlockStrategy() == CourseUnlockStrategy.OPEN_ALL) {
            orderedItems.forEach(si -> unlocked.put(si.getId(), true));
            return unlocked;
        }

        // SEQUENTIAL: first non-coding-task item always unlocked; each subsequent requires previous COMPLETED.
        // CODING_TASK items are transparent — they don't block the next item and don't require completion.
        // Items the student already completed are always unlocked regardless of new items inserted before them.
        boolean prevCompleted = true;
        for (int i = 0; i < orderedItems.size(); i++) {
            SectionItem item = orderedItems.get(i);
            if (item.getItemType() == ItemType.CODING_TASK) {
                unlocked.put(item.getId(), true);
                continue;
            }
            StudentProgress progress = progressMap.get(item.getId());
            if (progress != null && progress.getStatus() == ProgressStatus.COMPLETED) {
                unlocked.put(item.getId(), true);
                prevCompleted = true;
                continue;
            }
            boolean isUnlocked = (i == 0) || prevCompleted;
            unlocked.put(item.getId(), isUnlocked);
            prevCompleted = isUnlocked && progress != null && progress.getStatus() == ProgressStatus.COMPLETED;
        }
        return unlocked;
    }

    private OutlineSectionResponse buildSectionResponse(
            CourseSection section,
            List<SectionItem> items,
            Map<Long, StudentProgress> progressMap,
            Map<Long, Boolean> unlockedMap) {

        List<OutlineItemResponse> itemResponses = items.stream()
                .map(si -> buildItemResponse(
                        si,
                        progressMap.get(si.getId()),
                        unlockedMap.getOrDefault(si.getId(), false)))
                .collect(Collectors.toList());

        long completedCount = items.stream()
                .filter(si -> si.getItemType() != ItemType.CODING_TASK)
                .filter(si -> {
                    StudentProgress p = progressMap.get(si.getId());
                    return p != null && p.getStatus() == ProgressStatus.COMPLETED;
                })
                .count();

        long totalCount = items.stream()
                .filter(si -> si.getItemType() != ItemType.CODING_TASK)
                .count();

        boolean allLocked = itemResponses.stream().allMatch(OutlineItemResponse::isLocked);
        boolean allCompleted = totalCount > 0 && completedCount == totalCount;

        return OutlineSectionResponse.builder()
                .sectionId(section.getId())
                .title(section.getTitle())
                .description(section.getDescription())
                .sortOrder(section.getSortOrder())
                .isLocked(allLocked)
                .isCompleted(allCompleted)
                .completedItemsCount((int) completedCount)
                .totalItemsCount((int) totalCount)
                .items(itemResponses)
                .build();
    }

    private OutlineItemResponse buildItemResponse(
            SectionItem item,
            StudentProgress progress,
            boolean isUnlocked) {

        boolean isCompleted = progress != null && progress.getStatus() == ProgressStatus.COMPLETED;

        OutlineItemResponse.OutlineItemResponseBuilder builder = OutlineItemResponse.builder()
                .itemId(item.getId())
                .title(item.getTitle())
                .itemType(item.getItemType())
                .sortOrder(item.getSortOrder())
                .isCompleted(isCompleted)
                .isLocked(!isUnlocked);

        if (item.getItemType() == ItemType.VIDEO) {
            videoContentRepository.findByItemId(item.getId()).ifPresent(vc ->
                    builder.durationSeconds(vc.getDurationSeconds()));
            if (progress != null) {
                builder.resumePositionSeconds(progress.getLastWatchedPositionSeconds());
            }
        }

        if (item.getItemType() == ItemType.RESOURCE) {
            resourceContentRepository.findByItemId(item.getId()).ifPresent(rc ->
                    builder.resourceType(rc.getResourceType()));
        }

        return builder.build();
    }
}
