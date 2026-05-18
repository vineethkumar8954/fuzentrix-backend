package com.fuzentrix.backend.service;

import com.fuzentrix.backend.entity.SectionItem;
import com.fuzentrix.backend.enums.PublishStatus;
import org.springframework.stereotype.Component;

@Component
public class CourseContentGuard {

    /**
     * Blocks mutations to an item that is currently under review.
     * Published items are editable freely — changes go live immediately.
     */
    public void assertItemMutable(SectionItem item) {
        if (item.getStatus() == PublishStatus.IN_REVIEW) {
            throw new IllegalStateException(
                "Item is under review — no changes allowed until review is complete");
        }
    }
}
