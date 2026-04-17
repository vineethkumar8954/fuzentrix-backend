package com.fuzentrix.backend.enums;

public enum StatusAction {
    SUBMIT_FOR_REVIEW,   // instructor/admin: DRAFT | NEEDS_REVISION → IN_REVIEW
    APPROVE,             // reviewer/admin: IN_REVIEW → PUBLISHED
    REQUEST_REVISION,    // reviewer/admin: IN_REVIEW → NEEDS_REVISION
    UNPUBLISH            // admin only: PUBLISHED → DRAFT
}
