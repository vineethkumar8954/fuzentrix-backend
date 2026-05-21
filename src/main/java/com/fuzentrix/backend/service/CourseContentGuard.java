package com.fuzentrix.backend.service;

import com.fuzentrix.backend.exception.ConflictException;
import com.fuzentrix.backend.entity.SectionItem;
import com.fuzentrix.backend.enums.PublishStatus;
import org.springframework.stereotype.Component;

@Component
public class CourseContentGuard {

    public void assertItemMutable(SectionItem item) {
        if (item.getStatus() == PublishStatus.IN_REVIEW) {
            throw new ConflictException(
                "Item is under review — no changes allowed until the admin completes the review");
        }
        if (item.getStatus() == PublishStatus.PUBLISHED) {
            throw new ConflictException(
                "Cannot modify a published item. Contact an admin to unpublish the course first.");
        }
    }
}
