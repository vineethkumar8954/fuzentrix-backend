package com.fuzentrix.backend.service.admin;

import com.fuzentrix.backend.dto.request.admin.AdminCourseStatusRequest;
import com.fuzentrix.backend.dto.request.admin.AdminItemStatusRequest;
import com.fuzentrix.backend.dto.response.admin.AdminCourseDetailResponse;
import com.fuzentrix.backend.dto.response.admin.AdminCourseSummaryResponse;
import com.fuzentrix.backend.dto.response.admin.AdminReviewHistoryItemResponse;
import com.fuzentrix.backend.dto.response.admin.AdminSectionDeletionQueueResponse;
import com.fuzentrix.backend.entity.Course;
import com.fuzentrix.backend.entity.CourseSection;
import com.fuzentrix.backend.entity.ReviewLog;
import com.fuzentrix.backend.entity.User;
import com.fuzentrix.backend.entity.UserProfile;
import com.fuzentrix.backend.entity.SectionItem;
import com.fuzentrix.backend.enums.ContentReleaseTrack;
import com.fuzentrix.backend.enums.EnrollmentStatus;
import com.fuzentrix.backend.enums.PublishStatus;
import com.fuzentrix.backend.exception.BadRequestException;
import com.fuzentrix.backend.exception.ResourceNotFoundException;
import com.fuzentrix.backend.repository.CourseRepository;
import com.fuzentrix.backend.repository.CourseSectionRepository;
import com.fuzentrix.backend.repository.EnrollmentRepository;
import com.fuzentrix.backend.repository.ReviewLogRepository;
import com.fuzentrix.backend.repository.SectionItemRepository;
import com.fuzentrix.backend.repository.UserRepository;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class AdminCourseService {

    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of("createdAt", "title", "status", "updatedAt");

    private final CourseRepository courseRepository;
    private final CourseSectionRepository courseSectionRepository;
    private final SectionItemRepository sectionItemRepository;
    private final ReviewLogRepository reviewLogRepository;
    private final EnrollmentRepository enrollmentRepository;
    private final UserRepository userRepository;
    private final AdminAuditLogService auditLogService;

    @Transactional(readOnly = true)
    public Page<AdminCourseSummaryResponse> listCourses(
            String search, String status, UUID authorId, boolean includeDeleted,
            int page, int size, String sortBy, String sortDir) {

        if (!ALLOWED_SORT_FIELDS.contains(sortBy)) {
            throw new BadRequestException("Invalid sortBy: " + sortBy + ". Allowed: " + ALLOWED_SORT_FIELDS);
        }

        PublishStatus statusEnum = null;
        if (status != null) {
            try {
                statusEnum = PublishStatus.valueOf(status.toUpperCase());
            } catch (IllegalArgumentException e) {
                throw new BadRequestException("Invalid status: " + status);
            }
        }

        Sort sort = Sort.by(sortDir.equalsIgnoreCase("asc") ? Sort.Direction.ASC : Sort.Direction.DESC, sortBy);
        Pageable pageable = PageRequest.of(page, size, sort);

        Page<Course> courses = courseRepository.findAll(
                buildCourseSpec(search, statusEnum, authorId, includeDeleted), pageable);

        return courses.map(c -> {
            UserProfile profile = c.getAuthor().getUserProfile();
            return AdminCourseSummaryResponse.builder()
                    .courseId(c.getId())
                    .title(c.getTitle())
                    .status(c.getStatus().name())
                    .isDeleted(Boolean.TRUE.equals(c.getIsDeleted()))
                    .createdAt(c.getCreatedAt())
                    .updatedAt(c.getUpdatedAt())
                    .authorId(c.getAuthor().getId())
                    .authorEmail(c.getAuthor().getEmail())
                    .authorFullName(profile != null ? profile.getFullName() : null)
                    .thumbnailImgKey(c.getThumbnailImgKey())
                    .build();
        });
    }

    @Transactional(readOnly = true)
    public AdminCourseDetailResponse getCourseDetail(UUID courseId) {
        Course course = courseRepository.findByIdWithAuthor(courseId)
                .orElseThrow(() -> new ResourceNotFoundException("Course not found"));
        return buildDetailResponse(course);
    }

    @Transactional(readOnly = true)
    public Page<AdminReviewHistoryItemResponse> getReviewHistory(UUID courseId, int page, int size) {
        courseRepository.findById(courseId)
                .orElseThrow(() -> new ResourceNotFoundException("Course not found"));
        Pageable pageable = PageRequest.of(page, size);
        Page<ReviewLog> logs = reviewLogRepository.findByCourseIdOrderByCreatedAtDesc(courseId, pageable);

        Set<UUID> reviewerIds = logs.stream()
                .map(ReviewLog::getReviewerId)
                .filter(id -> id != null)
                .collect(Collectors.toSet());
        Map<UUID, String> reviewerEmails = userRepository.findAllById(reviewerIds).stream()
                .collect(Collectors.toMap(User::getId, User::getEmail));

        return logs.map(rl -> AdminReviewHistoryItemResponse.builder()
                .reviewLogId(rl.getId())
                .reviewerId(rl.getReviewerId())
                .reviewerEmail(rl.getReviewerId() != null ? reviewerEmails.get(rl.getReviewerId()) : null)
                .previousStatus(rl.getPreviousStatus() != null ? rl.getPreviousStatus().name() : null)
                .newStatus(rl.getNewStatus() != null ? rl.getNewStatus().name() : null)
                .feedbackComments(rl.getFeedbackComments())
                .createdAt(rl.getCreatedAt())
                .itemId(rl.getItem() != null ? rl.getItem().getId() : null)
                .itemTitle(rl.getItem() != null ? rl.getItem().getTitle() : null)
                .build());
    }

    @Transactional
    public AdminCourseDetailResponse updateCourseStatus(
            UUID courseId, AdminCourseStatusRequest req, UUID actorId, String ipAddress) {

        String action = req.getAction().toUpperCase();
        if (!Set.of("PUBLISH", "UNPUBLISH", "APPROVE_DELETE", "REJECT_DELETE", "REJECT_PUBLISH").contains(action)) {
            throw new BadRequestException(
                    "Unknown action: " + req.getAction() + ". Allowed: PUBLISH, UNPUBLISH, APPROVE_DELETE, REJECT_DELETE, REJECT_PUBLISH");
        }

        Course course = courseRepository.findById(courseId)
                .orElseThrow(() -> new ResourceNotFoundException("Course not found"));

        if (action.equals("PUBLISH")) {
            if (course.getStatus() != PublishStatus.DRAFT && course.getStatus() != PublishStatus.IN_REVIEW) {
                throw new BadRequestException("Only DRAFT or IN_REVIEW courses can be published");
            }
            boolean hasPublishedItem = sectionItemRepository
                    .existsByCourseIdAndStatus(courseId, PublishStatus.PUBLISHED);
            if (!hasPublishedItem) {
                throw new BadRequestException(
                        "Cannot publish a course with no approved items. Approve at least one item first.");
            }
            course.setStatus(PublishStatus.PUBLISHED);
            courseRepository.save(course);
            
            // Populate availableAt for DIRECT track items published without pre-scheduled date
            List<SectionItem> publishedItems = sectionItemRepository.findAllByCourseIdAndNotDeleted(courseId);
            OffsetDateTime publishedAt = OffsetDateTime.now();
            List<SectionItem> toBackfill = new ArrayList<>();
            for (SectionItem item : publishedItems) {
                if (item.getStatus() == PublishStatus.PUBLISHED
                        && item.getContentReleaseTrack() == ContentReleaseTrack.DIRECT
                        && item.getAvailableAt() == null) {
                    item.setAvailableAt(publishedAt);
                    toBackfill.add(item);
                }
            }
            if (!toBackfill.isEmpty()) {
                sectionItemRepository.saveAll(toBackfill);
            }
            
            auditLogService.log(actorId, "COURSE_PUBLISHED", "COURSE", courseId.toString(), Map.of(), ipAddress);

        } else if (action.equals("UNPUBLISH")) {
            if (course.getStatus() != PublishStatus.PUBLISHED) {
                throw new BadRequestException("Only PUBLISHED courses can be unpublished");
            }
            course.setStatus(PublishStatus.DRAFT);
            courseRepository.save(course);
            Map<String, Object> meta = req.getReason() != null
                    ? Map.of("reason", req.getReason()) : Map.of();
            auditLogService.log(actorId, "COURSE_UNPUBLISHED", "COURSE", courseId.toString(), meta, ipAddress);
        } else if (action.equals("REJECT_PUBLISH")) {
            if (course.getStatus() != PublishStatus.IN_REVIEW) {
                throw new BadRequestException("Only IN_REVIEW courses can have their publish request rejected");
            }
            course.setStatus(PublishStatus.NEEDS_REVISION);
            courseRepository.save(course);
            reviewLogRepository.save(ReviewLog.builder()
                    .course(course)
                    .reviewerId(actorId)
                    .previousStatus(PublishStatus.IN_REVIEW)
                    .newStatus(PublishStatus.NEEDS_REVISION)
                    .feedbackComments(req.getReason())
                    .build());
            auditLogService.log(actorId, "COURSE_PUBLISH_REJECTED", "COURSE", courseId.toString(),
                    req.getReason() != null ? Map.of("reason", req.getReason()) : Map.of(), ipAddress);
        } else if (action.equals("APPROVE_DELETE")) {
            if (course.getStatus() != PublishStatus.PENDING_DELETE) {
                throw new BadRequestException("Only PENDING_DELETE courses can be approved for deletion");
            }
            course.setStatus(PublishStatus.DRAFT);
            course.setIsDeleted(true);
            course.setDeletedAt(java.time.OffsetDateTime.now());
            course.setDeletedBy(actorId);
            enrollmentRepository.revokeAllActiveForCourse(
                    courseId, EnrollmentStatus.ACTIVE, EnrollmentStatus.REVOKED);
            courseRepository.save(course);
            reviewLogRepository.save(ReviewLog.builder()
                    .course(course)
                    .reviewerId(actorId)
                    .previousStatus(PublishStatus.PENDING_DELETE)
                    .newStatus(PublishStatus.DRAFT)
                    .feedbackComments(req.getReason())
                    .build());
            auditLogService.log(actorId, "COURSE_DELETION_APPROVED", "COURSE", courseId.toString(),
                    req.getReason() != null ? Map.of("reason", req.getReason()) : Map.of(), ipAddress);
        } else if (action.equals("REJECT_DELETE")) {
            if (course.getStatus() != PublishStatus.PENDING_DELETE) {
                throw new BadRequestException("Only PENDING_DELETE courses can be rejected for deletion");
            }
            course.setStatus(PublishStatus.DRAFT);
            courseRepository.save(course);
            reviewLogRepository.save(ReviewLog.builder()
                    .course(course)
                    .reviewerId(actorId)
                    .previousStatus(PublishStatus.PENDING_DELETE)
                    .newStatus(PublishStatus.DRAFT)
                    .feedbackComments(req.getReason())
                    .build());
            auditLogService.log(actorId, "COURSE_DELETION_REJECTED", "COURSE", courseId.toString(),
                    req.getReason() != null ? Map.of("reason", req.getReason()) : Map.of(), ipAddress);
        }

        return getCourseDetail(courseId);
    }

    @Transactional
    public void deleteCourse(UUID courseId, UUID actorId, String ipAddress) {
        Course course = courseRepository.findById(courseId)
                .orElseThrow(() -> new ResourceNotFoundException("Course not found"));
        if (Boolean.TRUE.equals(course.getIsDeleted())) {
            return; // idempotent
        }
        course.setIsDeleted(true);
        course.setDeletedAt(OffsetDateTime.now());
        course.setDeletedBy(actorId);
        enrollmentRepository.revokeAllActiveForCourse(
                courseId, EnrollmentStatus.ACTIVE, EnrollmentStatus.REVOKED);
        courseRepository.save(course);
        auditLogService.log(actorId, "COURSE_DELETED", "COURSE", courseId.toString(), Map.of(), ipAddress);
    }

    @Transactional
    public AdminCourseDetailResponse restoreCourse(UUID courseId, UUID actorId, String ipAddress) {
        Course course = courseRepository.findById(courseId)
                .orElseThrow(() -> new ResourceNotFoundException("Course not found"));
        if (!Boolean.TRUE.equals(course.getIsDeleted())) {
            throw new BadRequestException("Course is not currently deleted");
        }
        course.setIsDeleted(false);
        course.setDeletedAt(null);
        course.setDeletedBy(null);
        courseRepository.save(course);
        auditLogService.log(actorId, "COURSE_RESTORED", "COURSE", courseId.toString(), Map.of(), ipAddress);
        return getCourseDetail(courseId);
    }

    // --- helpers ---

    private AdminCourseDetailResponse buildDetailResponse(Course course) {
        List<Object[]> outlineRows = courseRepository.findCourseOutline(course.getId());

        Map<Long, List<AdminCourseDetailResponse.SectionItemOutline>> itemsBySection =
                sectionItemRepository.findAllByCourseIdAndNotDeleted(course.getId())
                        .stream()
                        .collect(Collectors.groupingBy(
                                si -> si.getSection().getId(),
                                Collectors.mapping(si -> AdminCourseDetailResponse.SectionItemOutline.builder()
                                        .itemId(si.getId())
                                        .title(si.getTitle())
                                        .type(si.getItemType().name())
                                        .status(si.getStatus().name())
                                        .sortOrder(si.getSortOrder())
                                        .contentReleaseTrack(si.getContentReleaseTrack().name())
                                        .availableAt(si.getAvailableAt() != null ? si.getAvailableAt() : (si.getStatus() == PublishStatus.PUBLISHED && si.getContentReleaseTrack() == ContentReleaseTrack.DIRECT ? si.getUpdatedAt() : null))
                                        .build(),
                                        Collectors.toList())));

        List<AdminCourseDetailResponse.SectionOutline> sections = new ArrayList<>();
        for (Object[] row : outlineRows) {
            Long sectionId = ((Number) row[0]).longValue();
            sections.add(AdminCourseDetailResponse.SectionOutline.builder()
                    .sectionId(sectionId)
                    .title((String) row[1])
                    .sortOrder(row[2] != null ? ((Number) row[2]).intValue() : 0)
                    .status((String) row[3])
                    .itemCount(row[4] != null ? ((Number) row[4]).longValue() : 0L)
                    .publishedItemCount(row[5] != null ? ((Number) row[5]).longValue() : 0L)
                    .items(itemsBySection.getOrDefault(sectionId, List.of()))
                    .build());
        }

        long[] counts = fetchEnrollmentCounts(course.getId());
        UserProfile profile = course.getAuthor().getUserProfile();

        return AdminCourseDetailResponse.builder()
                .courseId(course.getId())
                .title(course.getTitle())
                .description(course.getDescription())
                .status(course.getStatus().name())
                .thumbnailImgKey(course.getThumbnailImgKey())
                .unlockStrategy(course.getUnlockStrategy() != null ? course.getUnlockStrategy().name() : null)
                .isDeleted(Boolean.TRUE.equals(course.getIsDeleted()))
                .deletedAt(course.getDeletedAt())
                .deletedBy(course.getDeletedBy())
                .createdAt(course.getCreatedAt())
                .updatedAt(course.getUpdatedAt())
                .authorId(course.getAuthor().getId())
                .authorEmail(course.getAuthor().getEmail())
                .authorFullName(profile != null ? profile.getFullName() : null)
                .authorHeadline(profile != null ? profile.getHeadline() : null)
                .sections(sections)
                .activeEnrollments(counts[0])
                .completedEnrollments(counts[1])
                .revokedEnrollments(counts[2])
                .build();
    }

    private Specification<Course> buildCourseSpec(
            String search, PublishStatus status, UUID authorId, boolean includeDeleted) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();

            // Fetch-join author + profile only on data query, not the count query
            if (query != null && !Long.class.isAssignableFrom(query.getResultType())) {
                root.fetch("author", JoinType.INNER).fetch("userProfile", JoinType.LEFT);
                query.distinct(true);
            }

            if (search != null && !search.isBlank()) {
                predicates.add(cb.like(cb.lower(root.get("title")),
                        "%" + search.trim().toLowerCase() + "%"));
            }
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (authorId != null) {
                Join<Object, Object> author = root.join("author", JoinType.INNER);
                predicates.add(cb.equal(author.get("id"), authorId));
            }
            if (!includeDeleted) {
                predicates.add(cb.equal(root.get("isDeleted"), false));
            }

            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }

    private long[] fetchEnrollmentCounts(UUID courseId) {
        List<Object[]> rows = enrollmentRepository.countEnrollmentStatusByCourseId(courseId);
        if (rows == null || rows.isEmpty()) return new long[]{0, 0, 0};
        Object[] row = rows.get(0);
        return new long[]{
                row[0] != null ? ((Number) row[0]).longValue() : 0L,
                row[1] != null ? ((Number) row[1]).longValue() : 0L,
                row[2] != null ? ((Number) row[2]).longValue() : 0L
        };
    }

    @Transactional(readOnly = true)
    public List<AdminSectionDeletionQueueResponse> getSectionDeletionQueue() {
        List<CourseSection> sections = courseSectionRepository.findAllByStatusWithCourseAndAuthor(PublishStatus.PENDING_DELETE);
        return sections.stream().map(cs -> {
            Course c = cs.getCourse();
            User author = c.getAuthor();
            UserProfile profile = author.getUserProfile();
            return AdminSectionDeletionQueueResponse.builder()
                    .sectionId(cs.getId())
                    .sectionTitle(cs.getTitle())
                    .courseId(c.getId())
                    .courseTitle(c.getTitle())
                    .authorFullName(profile != null ? profile.getFullName() : author.getEmail())
                    .updatedAt(cs.getUpdatedAt())
                    .build();
        }).toList();
    }

    @Transactional
    public void updateSectionStatus(
            UUID courseId, Long sectionId, AdminItemStatusRequest req, UUID actorId, String ipAddress) {

        String action = req.getAction().toUpperCase();
        if (!Set.of("APPROVE_DELETE", "REJECT_DELETE").contains(action)) {
            throw new BadRequestException("Unknown action: " + req.getAction() + ". Allowed: APPROVE_DELETE, REJECT_DELETE");
        }

        CourseSection section = courseSectionRepository.findByIdAndCourseIdAndIsDeletedFalse(sectionId, courseId)
                .orElseThrow(() -> new ResourceNotFoundException("Section not found"));

        if (section.getStatus() != PublishStatus.PENDING_DELETE) {
            throw new BadRequestException("Section is not PENDING_DELETE");
        }

        if (action.equals("APPROVE_DELETE")) {
            OffsetDateTime now = OffsetDateTime.now();
            sectionItemRepository.softDeleteBySectionId(sectionId, now, actorId);

            section.setIsDeleted(true);
            section.setSortOrder(null);
            section.setUpdatedBy(actorId);
            section.setDeletedAt(now);
            section.setDeletedBy(actorId);
            courseSectionRepository.save(section);

            reviewLogRepository.save(ReviewLog.builder()
                    .course(section.getCourse())
                    .reviewerId(actorId)
                    .previousStatus(PublishStatus.PENDING_DELETE)
                    .newStatus(PublishStatus.PENDING_DELETE)
                    .feedbackComments(req.getReason())
                    .build());

            auditLogService.log(actorId, "SECTION_DELETION_APPROVED", "SECTION", sectionId.toString(),
                    req.getReason() != null ? Map.of("reason", req.getReason()) : Map.of(), ipAddress);
        } else if (action.equals("REJECT_DELETE")) {
            section.setStatus(PublishStatus.DRAFT);
            courseSectionRepository.save(section);

            reviewLogRepository.save(ReviewLog.builder()
                    .course(section.getCourse())
                    .reviewerId(actorId)
                    .previousStatus(PublishStatus.PENDING_DELETE)
                    .newStatus(PublishStatus.DRAFT)
                    .feedbackComments(req.getReason())
                    .build());

            auditLogService.log(actorId, "SECTION_DELETION_REJECTED", "SECTION", sectionId.toString(),
                    req.getReason() != null ? Map.of("reason", req.getReason()) : Map.of(), ipAddress);
        }
    }
}
