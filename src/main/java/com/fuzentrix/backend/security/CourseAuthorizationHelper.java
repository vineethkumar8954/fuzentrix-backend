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

    /**
     * Central authorization gate for all course-level operations.
     *
     * 1. Loads the course (404 if not found or soft-deleted).
     * 2. Checks the user holds the required permission — 403 if not.
     * 3. ADMIN with the permission → access granted (any course).
     *    INSTRUCTOR with the permission → access granted only if they are the author.
     *    Otherwise → 403.
     *
     * @return the loaded Course (so callers don't need to fetch it again)
     */
    public Course authorizeCourseAccess(UUID courseId, UUID currentUserId, String requiredPermission) {
        Course course = courseRepository.findByIdAndIsDeletedFalse(courseId)
                .orElseThrow(() -> new ResourceNotFoundException("Course not found"));

        if (!permissionResolver.hasPermission(currentUserId, requiredPermission)) {
            throw new AccessDeniedException("Missing permission: " + requiredPermission);
        }

        // Admins bypass ownership check; instructors can only access their own courses
        if (!isAdmin(currentUserId) && !course.getAuthor().getId().equals(currentUserId)) {
            throw new AccessDeniedException("Not authorized for this course");
        }

        return course;
    }

    private boolean isAdmin(UUID userId) {
        return permissionResolver.hasRole(userId, "ADMIN");
    }
}
