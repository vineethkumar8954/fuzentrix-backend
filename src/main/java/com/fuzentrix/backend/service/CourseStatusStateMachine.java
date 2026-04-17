package com.fuzentrix.backend.service;

import com.fuzentrix.backend.enums.PublishStatus;
import com.fuzentrix.backend.enums.StatusAction;
import org.springframework.stereotype.Component;

import java.util.Map;

@Component
public class CourseStatusStateMachine {

    // (currentStatus, action) → targetStatus
    private static final Map<PublishStatus, Map<StatusAction, PublishStatus>> TRANSITIONS = Map.of(
        PublishStatus.DRAFT, Map.of(
            StatusAction.SUBMIT_FOR_REVIEW, PublishStatus.IN_REVIEW
        ),
        PublishStatus.IN_REVIEW, Map.of(
            StatusAction.APPROVE,          PublishStatus.PUBLISHED,
            StatusAction.REQUEST_REVISION, PublishStatus.NEEDS_REVISION
        ),
        PublishStatus.NEEDS_REVISION, Map.of(
            StatusAction.SUBMIT_FOR_REVIEW, PublishStatus.IN_REVIEW
        ),
        PublishStatus.PUBLISHED, Map.of(
            StatusAction.UNPUBLISH, PublishStatus.DRAFT
        )
    );

    // action → required permission name
    private static final Map<StatusAction, String> ACTION_PERMISSIONS = Map.of(
        StatusAction.SUBMIT_FOR_REVIEW, "COURSE_PUBLISH",
        StatusAction.APPROVE,           "COURSE_REVIEW",
        StatusAction.REQUEST_REVISION,  "COURSE_REVIEW",
        StatusAction.UNPUBLISH,         "COURSE_DELETE"
    );

    /**
     * Returns the target status for the given action from the current status.
     * Throws IllegalStateException (HTTP 409) if the transition is not allowed.
     */
    public PublishStatus transition(PublishStatus currentStatus, StatusAction action) {
        Map<StatusAction, PublishStatus> allowed = TRANSITIONS.getOrDefault(currentStatus, Map.of());
        PublishStatus target = allowed.get(action);

        if (target == null) {
            throw new IllegalStateException(
                "Cannot perform " + action + " on a course with status " + currentStatus);
        }

        return target;
    }

    public String getRequiredPermission(StatusAction action) {
        return ACTION_PERMISSIONS.get(action);
    }
}
