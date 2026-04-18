package com.fuzentrix.backend.service.instructor;

import com.fuzentrix.backend.dto.request.CreateSectionRequest;
import com.fuzentrix.backend.dto.request.UpdateSectionRequest;
import com.fuzentrix.backend.dto.response.SectionResponse;
import com.fuzentrix.backend.entity.Course;
import com.fuzentrix.backend.entity.CourseSection;
import com.fuzentrix.backend.enums.PublishStatus;
import com.fuzentrix.backend.exception.BadRequestException;
import java.time.OffsetDateTime;
import com.fuzentrix.backend.repository.CourseSectionRepository;
import com.fuzentrix.backend.repository.SectionItemRepository;
import com.fuzentrix.backend.security.CourseAuthorizationHelper;
import com.fuzentrix.backend.security.ResourceOwnershipValidator;
import com.fuzentrix.backend.service.CourseContentGuard;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class InstructorSectionService {

    private final CourseSectionRepository sectionRepository;
    private final SectionItemRepository itemRepository;
    private final CourseAuthorizationHelper authHelper;
    private final ResourceOwnershipValidator resourceValidator;
    private final CourseContentGuard contentGuard;

    @Transactional
    public SectionResponse createSection(UUID courseId, CreateSectionRequest req, UUID userId) {
        Course course = authHelper.authorizeCourseAccess(courseId, userId, "SECTION_MANAGE");
        contentGuard.assertMutationAllowed(course);

        int sortOrder = sectionRepository.findMaxSortOrderByCourseId(courseId) + 1;

        CourseSection section = CourseSection.builder()
                .course(course)
                .title(req.getTitle())
                .description(req.getDescription())
                .sortOrder(sortOrder)
                .status(PublishStatus.DRAFT)
                .build();
        section.setCreatedBy(userId);
        section.setUpdatedBy(userId);

        return toSectionResponse(sectionRepository.save(section));
    }

    @Transactional(readOnly = true)
    public List<SectionResponse> listSections(UUID courseId, UUID userId) {
        authHelper.authorizeCourseAccess(courseId, userId, "SECTION_MANAGE");
        List<CourseSection> sections = sectionRepository.findByCourseIdAndIsDeletedFalseOrderBySortOrderAsc(courseId);
        Map<Long, long[]> counts = loadItemCounts(courseId);
        return sections.stream().map(s -> toSectionResponse(s, counts)).toList();
    }

    @Transactional
    public SectionResponse updateSection(UUID courseId, Long sectionId, UpdateSectionRequest req, UUID userId) {
        Course course = authHelper.authorizeCourseAccess(courseId, userId, "SECTION_MANAGE");
        CourseSection section = resourceValidator.validateSection(sectionId, courseId);
        contentGuard.assertMutationAllowed(course);
        contentGuard.assertSectionMutable(course, section);

        section.setTitle(req.getTitle());
        section.setDescription(req.getDescription());
        section.setUpdatedBy(userId);

        return toSectionResponse(sectionRepository.save(section));
    }

    @Transactional
    public void deleteSection(UUID courseId, Long sectionId, UUID userId) {
        Course course = authHelper.authorizeCourseAccess(courseId, userId, "SECTION_MANAGE");
        CourseSection section = resourceValidator.validateSection(sectionId, courseId);
        contentGuard.assertMutationAllowed(course);
        contentGuard.assertSectionMutable(course, section);

        OffsetDateTime now = OffsetDateTime.now();
        itemRepository.softDeleteBySectionId(sectionId, now, userId);

        section.setIsDeleted(true);
        section.setUpdatedBy(userId);
        section.setDeletedAt(now);
        section.setDeletedBy(userId);
        sectionRepository.save(section);
    }

    @Transactional
    public List<SectionResponse> reorderSections(UUID courseId, List<Long> sectionIds, UUID userId) {
        Course course = authHelper.authorizeCourseAccess(courseId, userId, "SECTION_MANAGE");
        contentGuard.assertMutationAllowed(course);

        if (course.getStatus() == PublishStatus.PUBLISHED) {
            throw new IllegalStateException("Cannot reorder sections on a published course");
        }

        if (sectionIds.size() != new HashSet<>(sectionIds).size()) {
            throw new BadRequestException("Duplicate section IDs in reorder request");
        }

        List<CourseSection> existingSections =
                sectionRepository.findByCourseIdAndIsDeletedFalseOrderBySortOrderAsc(courseId);

        Set<Long> existingIds = new HashSet<>();
        existingSections.forEach(s -> existingIds.add(s.getId()));

        if (!new HashSet<>(sectionIds).equals(existingIds)) {
            throw new BadRequestException("Must include all and only sections belonging to this course");
        }

        Map<Long, CourseSection> sectionMap = new HashMap<>();
        existingSections.forEach(s -> sectionMap.put(s.getId(), s));

        List<CourseSection> reordered = new java.util.ArrayList<>();
        for (int i = 0; i < sectionIds.size(); i++) {
            CourseSection section = sectionMap.get(sectionIds.get(i));
            section.setSortOrder(i + 1);
            section.setUpdatedBy(userId);
            reordered.add(section);
        }

        Map<Long, long[]> counts = loadItemCounts(courseId);
        return sectionRepository.saveAll(reordered).stream()
                .map(s -> toSectionResponse(s, counts)).toList();
    }

    // Loads [totalItems, publishedItems] per section in a single query.
    private Map<Long, long[]> loadItemCounts(UUID courseId) {
        return sectionRepository.countItemsByCourseId(courseId, PublishStatus.PUBLISHED)
                .stream()
                .collect(Collectors.toMap(
                        row -> (Long) row[0],
                        row -> new long[]{((Number) row[1]).longValue(), ((Number) row[2]).longValue()}
                ));
    }

    // Used for list/reorder responses where counts are batch-loaded.
    private SectionResponse toSectionResponse(CourseSection section, Map<Long, long[]> counts) {
        long[] c = counts.getOrDefault(section.getId(), new long[]{0L, 0L});
        return SectionResponse.builder()
                .id(section.getId())
                .title(section.getTitle())
                .description(section.getDescription())
                .sortOrder(section.getSortOrder())
                .status(section.getStatus().name())
                .itemCount((int) c[0])
                .publishedItemCount((int) c[1])
                .build();
    }

    // Used for single-section returns (create, update) — 2 queries is acceptable here.
    private SectionResponse toSectionResponse(CourseSection section) {
        int itemCount = (int) itemRepository.countNonDeletedBySectionId(section.getId());
        int publishedItemCount = (int) itemRepository.countNonDeletedBySectionIdAndStatus(
                section.getId(), PublishStatus.PUBLISHED);
        return SectionResponse.builder()
                .id(section.getId())
                .title(section.getTitle())
                .description(section.getDescription())
                .sortOrder(section.getSortOrder())
                .status(section.getStatus().name())
                .itemCount(itemCount)
                .publishedItemCount(publishedItemCount)
                .build();
    }
}
