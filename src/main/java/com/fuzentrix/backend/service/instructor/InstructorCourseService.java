package com.fuzentrix.backend.service.instructor;

import com.fuzentrix.backend.dto.request.CreateCourseRequest;
import com.fuzentrix.backend.dto.request.UpdateCourseRequest;
import com.fuzentrix.backend.dto.response.CourseSectionOutlineResponse;
import com.fuzentrix.backend.dto.response.CourseDetailResponse;
import com.fuzentrix.backend.dto.response.CourseResponse;
import com.fuzentrix.backend.entity.Course;
import com.fuzentrix.backend.entity.User;
import com.fuzentrix.backend.enums.CourseUnlockStrategy;
import com.fuzentrix.backend.enums.EnrollmentStatus;
import com.fuzentrix.backend.enums.PublishStatus;
import com.fuzentrix.backend.enums.StatusAction;
import com.fuzentrix.backend.exception.BadRequestException;
import com.fuzentrix.backend.exception.ResourceNotFoundException;
import java.time.OffsetDateTime;
import com.fuzentrix.backend.repository.CourseSectionRepository;
import com.fuzentrix.backend.repository.CourseRepository;
import com.fuzentrix.backend.repository.EnrollmentRepository;
import com.fuzentrix.backend.repository.SectionItemRepository;
import com.fuzentrix.backend.repository.UserRepository;
import com.fuzentrix.backend.security.CourseAuthorizationHelper;
import com.fuzentrix.backend.service.CourseStatusStateMachine;
import com.fuzentrix.backend.util.S3KeyGenerator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class InstructorCourseService {

    private final CourseRepository courseRepository;
    private final UserRepository userRepository;
    private final CourseSectionRepository sectionRepository;
    private final SectionItemRepository itemRepository;
    private final EnrollmentRepository enrollmentRepository;
    private final CourseAuthorizationHelper authHelper;
    private final CourseStatusStateMachine stateMachine;
    private final S3KeyGenerator s3KeyGenerator;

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
                        : CourseUnlockStrategy.SEQUENTIAL)
                .build();
        course.setCreatedBy(userId);
        course.setUpdatedBy(userId);

        return toCourseResponse(courseRepository.save(course));
    }

    @Transactional(readOnly = true)
    public List<CourseResponse> listCourses(UUID userId, PublishStatus status, Pageable pageable) {
        Page<Course> page = (status != null)
                ? courseRepository.findByAuthorIdAndStatusAndIsDeletedFalse(userId, status, pageable)
                : courseRepository.findByAuthorIdAndIsDeletedFalse(userId, pageable);
        return page.getContent().stream().map(this::toCourseResponse).toList();
    }

    @Transactional(readOnly = true)
    public List<CourseResponse> searchCourses(UUID userId, String query, Pageable pageable) {
        if (query == null || query.length() < 2 || query.length() > 100) {
            throw new BadRequestException("Search query must be between 2 and 100 characters");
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
                .thumbnailImgKey(course.getThumbnailImgKey())
                .createdAt(course.getCreatedAt())
                .sections(sections)
                .build();
    }

    @Transactional
    public CourseResponse updateCourse(UUID courseId, UpdateCourseRequest req, UUID userId) {
        log.debug("updateCourse courseId={} userId={}", courseId, userId);
        Course course = authHelper.loadAndAuthorize(courseId, userId);

        if (course.getStatus() == PublishStatus.PUBLISHED || course.getStatus() == PublishStatus.IN_REVIEW) {
            throw new IllegalStateException(
                "Cannot update course in " + course.getStatus() + " status");
        }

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
        course.setIsDeleted(true);
        course.setUpdatedBy(userId);
        course.setDeletedAt(OffsetDateTime.now());
        course.setDeletedBy(userId);
        courseRepository.save(course);
    }

    @Transactional
    public CourseResponse updateStatus(UUID courseId, StatusAction action, UUID userId) {
        log.debug("updateStatus courseId={} action={} userId={}", courseId, action, userId);
        Course course = authHelper.loadAndAuthorize(courseId, userId);

        PublishStatus newStatus = stateMachine.transition(course.getStatus(), action);
        course.setStatus(newStatus);
        course.setUpdatedBy(userId);

        if (action == StatusAction.APPROVE) {
            sectionRepository.updateStatusByCourseId(courseId, PublishStatus.PUBLISHED);
            itemRepository.updateStatusByCourseId(courseId, PublishStatus.PUBLISHED);
            int resetCount = enrollmentRepository.resetCompletedEnrollments(
                    courseId, EnrollmentStatus.ACTIVE, EnrollmentStatus.COMPLETED);
            if (resetCount > 0) {
                log.info("Reset {} COMPLETED enrollments to ACTIVE for course {} after publish", resetCount, courseId);
            }
        }

        return toCourseResponse(courseRepository.save(course));
    }

    private CourseResponse toCourseResponse(Course course) {
        return CourseResponse.builder()
                .id(course.getId())
                .title(course.getTitle())
                .description(course.getDescription())
                .status(course.getStatus().name())
                .thumbnailImgKey(course.getThumbnailImgKey())
                .createdAt(course.getCreatedAt())
                .build();
    }
}
