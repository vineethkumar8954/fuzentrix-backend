package com.fuzentrix.backend.service.instructor;

import com.fuzentrix.backend.dto.request.CreateCourseRequest;
import com.fuzentrix.backend.dto.request.UpdateCourseRequest;
import com.fuzentrix.backend.dto.response.CourseSectionOutlineResponse;
import com.fuzentrix.backend.dto.response.CourseDetailResponse;
import com.fuzentrix.backend.dto.response.CourseResponse;
import com.fuzentrix.backend.entity.Course;
import com.fuzentrix.backend.entity.User;
import com.fuzentrix.backend.enums.CourseUnlockStrategy;
import com.fuzentrix.backend.enums.PublishStatus;
import com.fuzentrix.backend.exception.BadRequestException;
import com.fuzentrix.backend.exception.ResourceNotFoundException;
import java.time.OffsetDateTime;
import com.fuzentrix.backend.repository.CourseSectionRepository;
import com.fuzentrix.backend.repository.CourseRepository;
import com.fuzentrix.backend.repository.UserRepository;
import com.fuzentrix.backend.security.CourseAuthorizationHelper;
import com.fuzentrix.backend.service.admin.AdminAuditLogService;
import com.fuzentrix.backend.util.S3KeyGenerator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class InstructorCourseService {

    private final CourseRepository courseRepository;
    private final UserRepository userRepository;
    private final CourseSectionRepository sectionRepository;
    private final CourseAuthorizationHelper authHelper;
    private final S3KeyGenerator s3KeyGenerator;
    private final AdminAuditLogService auditLogService;

    @Transactional
    public CourseResponse createCourse(CreateCourseRequest req, UUID userId) {
        log.debug("createCourse userId={}", userId);

        User author = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        Course course = Course.builder()
                .title(req.getTitle())
                .description(req.getDescription())
                .author(author)
                .status(PublishStatus.DRAFT)
                .unlockStrategy(req.getUnlockStrategy() != null
                        ? req.getUnlockStrategy()
                        : CourseUnlockStrategy.OPEN_ALL)
                .build();
        course.setCreatedBy(userId);
        course.setUpdatedBy(userId);

        return toCourseResponse(courseRepository.save(course));
    }

    @Transactional(readOnly = true)
    public List<CourseResponse> listCourses(UUID userId, PublishStatus status, Pageable pageable) {
        Page<Course> page;
        if (userId == null) {
            page = courseRepository.findAdminCourseList(null, status, null, false, pageable);
        } else {
            page = (status != null)
                    ? courseRepository.findByAuthorIdAndStatusAndIsDeletedFalse(userId, status, pageable)
                    : courseRepository.findByAuthorIdAndIsDeletedFalse(userId, pageable);
        }
        return page.getContent().stream().map(this::toCourseResponse).toList();
    }

    @Transactional(readOnly = true)
    public List<CourseResponse> searchCourses(UUID userId, String query, Pageable pageable) {
        if (query == null || query.length() < 2 || query.length() > 100) {
            throw new BadRequestException("Search query must be between 2 and 100 characters");
        }
        if (userId == null) {
            return courseRepository.findAdminCourseList(query, null, null, false, pageable)
                    .getContent().stream().map(this::toCourseResponse).toList();
        }
        return courseRepository.searchInstructorCourses(userId, query, pageable)
                .getContent().stream().map(this::toCourseResponse).toList();
    }

    @Transactional(readOnly = true)
    public CourseDetailResponse getCourse(UUID courseId, UUID userId) {
        Course course = authHelper.loadAndAuthorize(courseId, userId);
        List<Object[]> rows = courseRepository.findCourseOutline(courseId);

        List<CourseSectionOutlineResponse> sections = rows.stream().map(row ->
            CourseSectionOutlineResponse.builder()
                    .sectionId(((Number) row[0]).longValue())
                    .title((String) row[1])
                    .sortOrder(((Number) row[2]).intValue())
                    .status((String) row[3])
                    .itemCount(((Number) row[4]).longValue())
                    .publishedItemCount(((Number) row[5]).longValue())
                    .build()
        ).toList();

        return CourseDetailResponse.builder()
                .id(course.getId())
                .title(course.getTitle())
                .description(course.getDescription())
                .status(course.getStatus().name())
                .unlockStrategy(course.getUnlockStrategy())
                .thumbnailImgKey(course.getThumbnailImgKey())
                .createdAt(course.getCreatedAt())
                .sections(sections)
                .build();
    }

    @Transactional
    public CourseResponse updateCourse(UUID courseId, UpdateCourseRequest req, UUID userId) {
        log.debug("updateCourse courseId={} userId={}", courseId, userId);
        Course course = authHelper.loadAndAuthorize(courseId, userId);

        if (req.getThumbnailImgKey() != null) {
            s3KeyGenerator.validateS3Key(req.getThumbnailImgKey(), courseId);
        }

        course.setTitle(req.getTitle());
        course.setDescription(req.getDescription());
        if (req.getThumbnailImgKey() != null) {
            course.setThumbnailImgKey(req.getThumbnailImgKey());
        }
        if (req.getUnlockStrategy() != null) {
            course.setUnlockStrategy(req.getUnlockStrategy());
        }
        course.setUpdatedBy(userId);

        return toCourseResponse(courseRepository.save(course));
    }

    @Transactional
    public void deleteCourse(UUID courseId, UUID userId) {
        log.debug("deleteCourse courseId={} userId={}", courseId, userId);
        Course course = authHelper.loadAndAuthorize(courseId, userId);
        if (course.getStatus() == PublishStatus.PUBLISHED) {
            throw new BadRequestException("Cannot delete a published course. Unpublish it first.");
        }
        if (course.getStatus() == PublishStatus.PENDING_DELETE) {
            throw new BadRequestException("Course deletion is already pending review.");
        }

        boolean hasInReviewItems = course.getSections().stream()
                .flatMap(s -> s.getItems().stream())
                .anyMatch(i -> i.getStatus() == PublishStatus.IN_REVIEW);

        if (hasInReviewItems) {
            throw new BadRequestException(
                    "This course has items currently under admin review. Withdraw those items from review first, then retry deleting the course.");
        }

        boolean hasPublishedItems = course.getSections().stream()
                .flatMap(s -> s.getItems().stream())
                .anyMatch(i -> i.getStatus() == PublishStatus.PUBLISHED);

        if (course.getStatus() == PublishStatus.DRAFT && !hasPublishedItems) {
            course.setIsDeleted(true);
            course.setDeletedAt(OffsetDateTime.now());
            course.setDeletedBy(userId);
        } else {
            course.setStatus(PublishStatus.PENDING_DELETE);
        }

        course.setUpdatedBy(userId);
        courseRepository.save(course);
    }

    @Transactional
    public CourseResponse updateCourseStatus(UUID courseId, String action, UUID userId) {
        log.info("updateCourseStatus courseId={} action={} userId={}", courseId, action, userId);
        Course course = authHelper.loadAndAuthorize(courseId, userId);
        String upperAction = action.toUpperCase();

        if (upperAction.equals("SUBMIT_FOR_REVIEW")) {
            if (course.getStatus() != PublishStatus.DRAFT && course.getStatus() != PublishStatus.NEEDS_REVISION) {
                throw new BadRequestException("Only courses in DRAFT or NEEDS_REVISION can be submitted for publish review");
            }

            boolean hasPublishedItem = course.getSections().stream()
                    .flatMap(s -> s.getItems().stream())
                    .anyMatch(i -> i.getStatus() == PublishStatus.PUBLISHED);

            if (!hasPublishedItem) {
                throw new BadRequestException("Course must have at least one published item to be submitted for review");
            }
            course.setStatus(PublishStatus.IN_REVIEW);
            course.setUpdatedBy(userId);
            courseRepository.save(course);
            auditLogService.log(userId, "COURSE_SUBMITTED_FOR_REVIEW", "COURSE", courseId.toString(), Map.of(), null);
        } else if (upperAction.equals("WITHDRAW")) {
            if (course.getStatus() != PublishStatus.IN_REVIEW) {
                throw new BadRequestException("Only courses IN_REVIEW can be withdrawn");
            }
            course.setStatus(PublishStatus.DRAFT);
            course.setUpdatedBy(userId);
            courseRepository.save(course);
            auditLogService.log(userId, "COURSE_REVIEW_WITHDRAWN", "COURSE", courseId.toString(), Map.of(), null);
        } else {
            throw new BadRequestException("Unknown action: " + action);
        }

        return toCourseResponse(course);
    }

    private CourseResponse toCourseResponse(Course course) {
        return CourseResponse.builder()
                .id(course.getId())
                .title(course.getTitle())
                .description(course.getDescription())
                .status(course.getStatus().name())
                .unlockStrategy(course.getUnlockStrategy())
                .thumbnailImgKey(course.getThumbnailImgKey())
                .createdAt(course.getCreatedAt())
                .build();
    }
}
