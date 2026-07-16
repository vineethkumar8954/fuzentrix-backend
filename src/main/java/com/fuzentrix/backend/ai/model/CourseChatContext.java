package com.fuzentrix.backend.ai.model;

import java.util.List;

public record CourseChatContext(
        String courseTitle,
        String courseDescription,
        List<String> visibleSectionTitles,
        CourseChatItemContext activeItem,
        boolean usedItemContext) {

    public String renderPromptContext() {
        StringBuilder context = new StringBuilder();
        context.append("Course title: ").append(courseTitle).append('\n');
        context.append("Course description: ").append(courseDescription).append('\n');
        context.append("Visible course sections:\n");

        for (String sectionTitle : visibleSectionTitles) {
            context.append("- ").append(sectionTitle).append('\n');
        }

        if (activeItem != null) {
            context.append('\n');
            context.append("Active lesson title: ").append(activeItem.title()).append('\n');
            context.append("Active lesson type: ").append(activeItem.type()).append('\n');
            for (String detail : activeItem.details()) {
                context.append(detail).append('\n');
            }
        }

        return context.toString().trim();
    }
}
