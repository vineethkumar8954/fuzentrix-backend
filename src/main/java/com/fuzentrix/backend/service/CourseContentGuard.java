package com.fuzentrix.backend.service;

import com.fuzentrix.backend.entity.Course;
import com.fuzentrix.backend.entity.CourseSection;
import com.fuzentrix.backend.enums.PublishStatus;
import org.springframework.stereotype.Component;

@Component
public class CourseContentGuard {

    /**
     * Blocks ALL mutations when a course is IN_REVIEW.
     * A reviewer is actively evaluating — any edit invalidates their work.
     * Call this FIRST in every section / item / question write method.
     */
    public void assertMutationAllowed(Course course) {
        if (course.getStatus() == PublishStatus.IN_REVIEW) {
            throw new IllegalStateException(
                "Course is under review — no changes allowed until review is complete");
        }
    }

    /**
     * On a PUBLISHED course, blocks mutations to content that existed at publish time.
     * When APPROVE is applied, all sections/items are cascaded to status=PUBLISHED.
     * Sections added after publish start as DRAFT and remain editable.
     * Call AFTER assertMutationAllowed().
     */
    public void assertSectionMutable(Course course, CourseSection section) {
        if (course.getStatus() == PublishStatus.PUBLISHED
                && section.getStatus() == PublishStatus.PUBLISHED) {
            throw new IllegalStateException(
                "Cannot modify existing content on a published course — add new sections only");
        }
    }
}
