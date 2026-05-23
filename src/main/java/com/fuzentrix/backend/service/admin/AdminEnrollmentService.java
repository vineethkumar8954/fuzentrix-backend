package com.fuzentrix.backend.service.admin;

import com.fuzentrix.backend.dto.request.admin.AdminEnrollUsersRequest;
import com.fuzentrix.backend.dto.request.admin.AdminEnrollmentStatusRequest;
import com.fuzentrix.backend.dto.response.admin.AdminAssignableCourseResponse;
import com.fuzentrix.backend.dto.response.admin.AdminEnrollUsersResponse;
import com.fuzentrix.backend.dto.response.admin.AdminEnrollmentDetailResponse;
import com.fuzentrix.backend.dto.response.admin.AdminEnrollmentSummaryResponse;
import com.fuzentrix.backend.dto.response.admin.AdminMemberLookupResponse;
import com.fuzentrix.backend.entity.Course;
import com.fuzentrix.backend.entity.Role;
import com.fuzentrix.backend.entity.Enrollment;
import com.fuzentrix.backend.entity.User;
import com.fuzentrix.backend.entity.UserProfile;
import com.fuzentrix.backend.enums.EnrollmentStatus;
import com.fuzentrix.backend.enums.EnrollmentType;
import com.fuzentrix.backend.enums.PublishStatus;
import com.fuzentrix.backend.exception.BadRequestException;
import com.fuzentrix.backend.exception.ConflictException;
import com.fuzentrix.backend.exception.ResourceNotFoundException;
import com.fuzentrix.backend.repository.CourseRepository;
import com.fuzentrix.backend.repository.EnrollmentRepository;
import com.fuzentrix.backend.repository.SectionItemRepository;
import com.fuzentrix.backend.repository.UserRepository;
import com.fuzentrix.backend.util.IdentityNormalizationUtil;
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
public class AdminEnrollmentService {

    private static final Set<String> ALLOWED_SORT_FIELDS =
            Set.of("enrolledAt", "completionPercentage", "lastAccessedAt");
    private static final Set<String> ASSIGNABLE_COURSE_SORT_FIELDS =
            Set.of("title", "updatedAt", "createdAt");

    private final EnrollmentRepository enrollmentRepository;
    private final UserRepository userRepository;
    private final CourseRepository courseRepository;
    private final SectionItemRepository sectionItemRepository;
    private final AdminAuditLogService auditLogService;

    @Transactional(readOnly = true)
    public AdminMemberLookupResponse lookupMemberByIdentity(String identity) {
        if (identity == null || identity.isBlank()) {
            throw new BadRequestException("identity is required");
        }

        String trimmed = identity.trim();
        String email = trimmed.contains("@") ? IdentityNormalizationUtil.normalizeEmail(trimmed) : null;
        String mobileNumber = email == null
                ? IdentityNormalizationUtil.normalizeIndianMobile(trimmed)
                : null;

        List<User> matches = email != null
                ? userRepository.findAllByExactEmailWithProfileAndRoles(email)
                : userRepository.findAllByExactMobileWithProfileAndRoles(mobileNumber);
        if (matches.isEmpty()) {
            throw new ResourceNotFoundException("Member not found");
        }
        if (matches.size() > 1) {
            throw new ConflictException("Multiple members matched this identity");
        }

        User user = matches.get(0);
        UserProfile profile = user.getUserProfile();

        return AdminMemberLookupResponse.builder()
                .userId(user.getId())
                .email(user.getEmail())
                .fullName(profile != null ? profile.getFullName() : null)
                .mobileNumber(profile != null ? profile.getMobileNumber() : null)
                .roles(user.getRoles().stream().map(Role::getName).sorted().toList())
                .isActive(user.getIsActive())
                .enrollmentCount(enrollmentRepository.countByUserId(user.getId()))
                .build();
    }

    @Transactional(readOnly = true)
    public Page<AdminAssignableCourseResponse> listAssignableCourses(
            String search, int page, int size, String sortBy, String sortDir) {

        if (!ASSIGNABLE_COURSE_SORT_FIELDS.contains(sortBy)) {
            throw new BadRequestException(
                    "Invalid sortBy: " + sortBy + ". Allowed: " + ASSIGNABLE_COURSE_SORT_FIELDS);
        }

        Sort sort = Sort.by(
                sortDir.equalsIgnoreCase("desc") ? Sort.Direction.DESC : Sort.Direction.ASC, sortBy);
        Pageable pageable = PageRequest.of(page, size, sort);

        Page<Course> courses = courseRepository.findAll((root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();

            if (query != null && !Long.class.isAssignableFrom(query.getResultType())) {
                root.fetch("author", JoinType.INNER).fetch("userProfile", JoinType.LEFT);
                query.distinct(true);
            }

            predicates.add(cb.equal(root.get("status"), PublishStatus.PUBLISHED));
            predicates.add(cb.equal(root.get("isDeleted"), false));

            if (search != null && !search.isBlank()) {
                predicates.add(cb.like(
                        cb.lower(root.get("title")),
                        "%" + search.trim().toLowerCase() + "%"));
            }

            return cb.and(predicates.toArray(Predicate[]::new));
        }, pageable);

        return courses.map(this::buildAssignableCourseResponse);
    }

    @Transactional(readOnly = true)
    public Page<AdminEnrollmentSummaryResponse> listEnrollments(
            UUID userId, UUID courseId, String status, String type,
            int page, int size, String sortBy, String sortDir) {

        if (!ALLOWED_SORT_FIELDS.contains(sortBy)) {
            throw new BadRequestException("Invalid sortBy: " + sortBy + ". Allowed: " + ALLOWED_SORT_FIELDS);
        }

        EnrollmentStatus statusEnum = null;
        if (status != null) {
            try {
                statusEnum = EnrollmentStatus.valueOf(status.toUpperCase());
            } catch (IllegalArgumentException e) {
                throw new BadRequestException("Invalid status: " + status);
            }
        }
        EnrollmentType typeEnum = null;
        if (type != null) {
            try {
                typeEnum = EnrollmentType.valueOf(type.toUpperCase());
            } catch (IllegalArgumentException e) {
                throw new BadRequestException("Invalid type: " + type);
            }
        }

        Sort sort = Sort.by(
                sortDir.equalsIgnoreCase("asc") ? Sort.Direction.ASC : Sort.Direction.DESC, sortBy);
        Pageable pageable = PageRequest.of(page, size, sort);

        Page<Enrollment> enrollments = enrollmentRepository.findAll(
                buildEnrollmentSpec(userId, courseId, statusEnum, typeEnum), pageable);

        return enrollments.map(e -> {
            UserProfile profile = e.getUser().getUserProfile();
            return AdminEnrollmentSummaryResponse.builder()
                    .enrollmentId(e.getId())
                    .enrollmentStatus(e.getStatus().name())
                    .enrollmentType(e.getType().name())
                    .enrolledAt(e.getEnrolledAt())
                    .completedAt(e.getCompletedAt())
                    .completionPercentage(e.getCompletionPercentage())
                    .lastAccessedAt(e.getLastAccessedAt())
                    .userId(e.getUser().getId())
                    .userEmail(e.getUser().getEmail())
                    .userFullName(profile != null ? profile.getFullName() : null)
                    .courseId(e.getCourse().getId())
                    .courseTitle(e.getCourse().getTitle())
                    .courseStatus(e.getCourse().getStatus().name())
                    .build();
        });
    }

    @Transactional(readOnly = true)
    public AdminEnrollmentDetailResponse getEnrollmentDetail(UUID enrollmentId) {
        Enrollment e = enrollmentRepository.findByIdWithJoins(enrollmentId)
                .orElseThrow(() -> new ResourceNotFoundException("Enrollment not found"));
        return buildDetailResponse(e);
    }

    @Transactional
    public AdminEnrollUsersResponse enrollUsers(
            AdminEnrollUsersRequest req, UUID actorId, String ipAddress) {

        Course course = courseRepository.findById(req.getCourseId())
                .orElseThrow(() -> new ResourceNotFoundException("Course not found"));

        if (course.getStatus() != PublishStatus.PUBLISHED || Boolean.TRUE.equals(course.getIsDeleted())) {
            throw new BadRequestException("Course is not available for enrollment");
        }

        List<UUID> userIds = req.getUserIds();
        Map<UUID, User> userMap = userRepository.findAllById(userIds).stream()
                .collect(Collectors.toMap(User::getId, u -> u));
        Map<UUID, Enrollment> enrollmentMap = enrollmentRepository
                .findByCourseIdAndUserIdIn(req.getCourseId(), userIds).stream()
                .collect(Collectors.toMap(e -> e.getUser().getId(), e -> e));

        int enrolled = 0, reactivated = 0, skipped = 0;
        List<AdminEnrollUsersResponse.EnrollError> errors = new ArrayList<>();
        OffsetDateTime now = OffsetDateTime.now();

        for (UUID userId : userIds) {
            User user = userMap.get(userId);
            if (user == null) {
                errors.add(AdminEnrollUsersResponse.EnrollError.builder()
                        .userId(userId).reason("User not found").build());
                continue;
            }
            if (!Boolean.TRUE.equals(user.getIsActive())) {
                errors.add(AdminEnrollUsersResponse.EnrollError.builder()
                        .userId(userId).reason("User is not active").build());
                continue;
            }

            Enrollment existing = enrollmentMap.get(userId);

            if (existing != null) {
                if (existing.getStatus() == EnrollmentStatus.ACTIVE
                        || existing.getStatus() == EnrollmentStatus.COMPLETED) {
                    skipped++;
                } else {
                    existing.setStatus(EnrollmentStatus.ACTIVE);
                    existing.setEnrolledAt(now);
                    existing.setEnrolledBy(actorId);
                    existing.setUpdatedAt(now);
                    enrollmentRepository.save(existing);
                    reactivated++;
                    auditLogService.log(actorId, "ENROLLMENT_REACTIVATED", "ENROLLMENT",
                            existing.getId().toString(),
                            Map.of("courseId", req.getCourseId().toString()), ipAddress);
                }
            } else {
                Enrollment newEnrollment = Enrollment.builder()
                        .user(user)
                        .course(course)
                        .status(EnrollmentStatus.ACTIVE)
                        .type(EnrollmentType.MANUAL_ADMIN)
                        .enrolledBy(actorId)
                        .enrolledAt(now)
                        .build();
                Enrollment saved = enrollmentRepository.save(newEnrollment);
                enrolled++;
                auditLogService.log(actorId, "ENROLLMENT_CREATED", "ENROLLMENT",
                        saved.getId().toString(),
                        Map.of("courseId", req.getCourseId().toString(), "enrolledBy", actorId.toString()),
                        ipAddress);
            }
        }

        return AdminEnrollUsersResponse.builder()
                .enrolled(enrolled)
                .reactivated(reactivated)
                .skipped(skipped)
                .errors(errors)
                .build();
    }

    @Transactional
    public AdminEnrollmentDetailResponse updateEnrollmentStatus(
            UUID enrollmentId, AdminEnrollmentStatusRequest req, UUID actorId, String ipAddress) {

        String status = req.getStatus().toUpperCase();
        if (status.equals("COMPLETED")) {
            throw new BadRequestException("COMPLETED status cannot be set directly; it is computed");
        }
        if (!status.equals("ACTIVE") && !status.equals("REVOKED")) {
            throw new BadRequestException("Invalid status: " + req.getStatus() + ". Allowed: ACTIVE, REVOKED");
        }

        Enrollment enrollment = enrollmentRepository.findByIdWithJoins(enrollmentId)
                .orElseThrow(() -> new ResourceNotFoundException("Enrollment not found"));

        EnrollmentStatus newStatus = EnrollmentStatus.valueOf(status);
        enrollment.setStatus(newStatus);
        enrollment.setUpdatedAt(OffsetDateTime.now());
        enrollmentRepository.save(enrollment);

        String action = status.equals("REVOKED") ? "ENROLLMENT_REVOKED" : "ENROLLMENT_REACTIVATED";
        Map<String, Object> meta = req.getReason() != null
                ? Map.of("reason", req.getReason()) : Map.of();
        auditLogService.log(actorId, action, "ENROLLMENT", enrollmentId.toString(), meta, ipAddress);

        return buildDetailResponse(enrollment);
    }

    // --- helpers ---

    private AdminEnrollmentDetailResponse buildDetailResponse(Enrollment e) {
        int totalCompletable = (int) sectionItemRepository
                .countCompletablePublishedItemsByCourseId(e.getCourse().getId(),
                        com.fuzentrix.backend.enums.PublishStatus.PUBLISHED,
                        com.fuzentrix.backend.enums.ItemType.CODING_TASK);
        UserProfile profile = e.getUser().getUserProfile();

        return AdminEnrollmentDetailResponse.builder()
                .enrollmentId(e.getId())
                .status(e.getStatus().name())
                .type(e.getType().name())
                .enrolledAt(e.getEnrolledAt())
                .enrolledBy(e.getEnrolledBy())
                .completionPercentage(e.getCompletionPercentage())
                .completedItemsCount(e.getCompletedItemsCount())
                .totalCompletableItems(totalCompletable)
                .completedAt(e.getCompletedAt())
                .lastAccessedAt(e.getLastAccessedAt())
                .progressRecalculatedAt(e.getProgressRecalculatedAt())
                .userId(e.getUser().getId())
                .userEmail(e.getUser().getEmail())
                .userFullName(profile != null ? profile.getFullName() : null)
                .courseId(e.getCourse().getId())
                .courseTitle(e.getCourse().getTitle())
                .build();
    }

    private AdminAssignableCourseResponse buildAssignableCourseResponse(Course course) {
        UserProfile profile = course.getAuthor().getUserProfile();
        long[] counts = fetchEnrollmentCounts(course.getId());

        return AdminAssignableCourseResponse.builder()
                .courseId(course.getId())
                .title(course.getTitle())
                .status(course.getStatus().name())
                .updatedAt(course.getUpdatedAt())
                .authorId(course.getAuthor().getId())
                .authorEmail(course.getAuthor().getEmail())
                .authorFullName(profile != null ? profile.getFullName() : null)
                .activeEnrollments(counts[0])
                .completedEnrollments(counts[1])
                .revokedEnrollments(counts[2])
                .build();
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

    private Specification<Enrollment> buildEnrollmentSpec(
            UUID userId, UUID courseId, EnrollmentStatus status, EnrollmentType type) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();

            if (query != null && !Long.class.isAssignableFrom(query.getResultType())) {
                root.fetch("user", JoinType.INNER).fetch("userProfile", JoinType.LEFT);
                root.fetch("course", JoinType.INNER);
                query.distinct(true);
            }

            if (userId != null)   predicates.add(cb.equal(root.get("user").get("id"), userId));
            if (courseId != null) predicates.add(cb.equal(root.get("course").get("id"), courseId));
            if (status != null)   predicates.add(cb.equal(root.get("status"), status));
            if (type != null)     predicates.add(cb.equal(root.get("type"), type));

            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }
}
