package com.fuzentrix.backend.security;

import com.fuzentrix.backend.entity.Course;
import com.fuzentrix.backend.exception.ResourceNotFoundException;
import com.fuzentrix.backend.repository.CourseRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
@RequiredArgsConstructor
public class CourseAuthorizationHelper {

    private final CourseRepository courseRepository;
    private final PermissionResolver permissionResolver;

    public Course loadAndAuthorize(UUID courseId, UUID currentUserId) {
        Course course = courseRepository.findByIdAndIsDeletedFalse(courseId)
                .orElseThrow(() -> new ResourceNotFoundException("Course not found"));

        if (!canManageOrReviewAnyCourse(currentUserId) && !course.getAuthor().getId().equals(currentUserId)) {
            throw new AccessDeniedException("Not authorized for this course");
        }

        return course;
    }

    private boolean canManageOrReviewAnyCourse(UUID userId) {
        return permissionResolver.hasPermission(userId, "COURSE_MANAGE")
                || permissionResolver.hasPermission(userId, "COURSE_REVIEW");
    }
}
