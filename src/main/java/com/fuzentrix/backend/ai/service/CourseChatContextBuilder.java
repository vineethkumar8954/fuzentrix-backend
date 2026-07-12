package com.fuzentrix.backend.ai.service;

import com.fuzentrix.backend.ai.model.CourseChatContext;
import com.fuzentrix.backend.entity.Course;
import com.fuzentrix.backend.entity.CourseSection;
import com.fuzentrix.backend.entity.CodingTask;
import com.fuzentrix.backend.entity.Enrollment;
import com.fuzentrix.backend.entity.Quiz;
import com.fuzentrix.backend.entity.ResourceContent;
import com.fuzentrix.backend.entity.SectionItem;
import com.fuzentrix.backend.enums.ContentReleaseTrack;
import com.fuzentrix.backend.enums.PublishStatus;
import com.fuzentrix.backend.repository.CodingTaskRepository;
import com.fuzentrix.backend.repository.QuizRepository;
import com.fuzentrix.backend.repository.ResourceContentRepository;
import com.fuzentrix.backend.repository.SectionItemRepository;
import com.fuzentrix.backend.service.student.ProgressRecalculationService;
import com.fuzentrix.backend.service.student.StudentItemService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

@Service
public class CourseChatContextBuilder {

    private static final List<ContentReleaseTrack> ANNOUNCED_TRACKS =
            List.of(ContentReleaseTrack.ANNOUNCED);

    private final StudentItemService studentItemService;
    private final SectionItemRepository sectionItemRepository;
    private final CodingTaskRepository codingTaskRepository;
    private final QuizRepository quizRepository;
    private final ResourceContentRepository resourceContentRepository;
    private final ProgressRecalculationService progressRecalculationService;

    public CourseChatContextBuilder(
            StudentItemService studentItemService,
            SectionItemRepository sectionItemRepository,
            CodingTaskRepository codingTaskRepository,
            QuizRepository quizRepository,
            ResourceContentRepository resourceContentRepository,
            ProgressRecalculationService progressRecalculationService) {
        this.studentItemService = studentItemService;
        this.sectionItemRepository = sectionItemRepository;
        this.codingTaskRepository = codingTaskRepository;
        this.quizRepository = quizRepository;
        this.resourceContentRepository = resourceContentRepository;
        this.progressRecalculationService = progressRecalculationService;
    }

    @Transactional(readOnly = true)
    public CourseChatContext build(UUID courseId, UUID userId, Long itemId) {
        Enrollment enrollment = studentItemService.requireActiveEnrollment(userId, courseId);
        Course course = enrollment.getCourse();
        List<SectionItem> visibleItems = sectionItemRepository.findVisibleItemsForCourse(
                courseId, PublishStatus.PUBLISHED, ANNOUNCED_TRACKS);

        StringBuilder context = new StringBuilder();
        context.append("Course title: ").append(orFallback(course.getTitle())).append('\n');
        context.append("Course description: ").append(orFallback(course.getDescription())).append('\n');
        context.append("Visible course sections:\n");

        visibleItems.stream()
                .map(SectionItem::getSection)
                .distinct()
                .sorted(Comparator.comparingInt(CourseSection::getSortOrder))
                .forEach(section -> context.append("- ").append(orFallback(section.getTitle())).append('\n'));

        boolean usedItemContext = false;
        if (itemId != null) {
            SectionItem selectedItem = resolveAccessibleItem(enrollment, courseId, itemId, visibleItems);
            if (selectedItem != null) {
                appendItemContext(context, selectedItem);
                usedItemContext = true;
            }
        }

        return new CourseChatContext(context.toString().trim(), usedItemContext);
    }

    private SectionItem resolveAccessibleItem(
            Enrollment enrollment,
            UUID courseId,
            Long itemId,
            List<SectionItem> visibleItems) {
        OffsetDateTime now = OffsetDateTime.now();
        return visibleItems.stream()
                .filter(item -> item.getId().equals(itemId))
                .filter(item -> item.getStatus() == PublishStatus.PUBLISHED)
                .filter(item -> item.getAvailableAt() == null || !item.getAvailableAt().isAfter(now))
                .filter(item -> progressRecalculationService.isItemUnlocked(enrollment, item, courseId))
                .findFirst()
                .orElse(null);
    }

    private void appendItemContext(StringBuilder context, SectionItem item) {
        context.append('\n');
        context.append("Active lesson title: ").append(orFallback(item.getTitle())).append('\n');
        context.append("Active lesson type: ").append(item.getItemType().name()).append('\n');

        switch (item.getItemType()) {
            case CODING_TASK -> appendCodingTaskContext(context, item);
            case RESOURCE -> appendResourceContext(context, item);
            case QUIZ -> appendQuizContext(context, item);
            case VIDEO -> context.append("Active lesson detail: Detailed video transcript/content is not available right now.\n");
        }
    }

    private void appendCodingTaskContext(StringBuilder context, SectionItem item) {
        CodingTask codingTask = codingTaskRepository.findByItemId(item.getId()).orElse(null);
        if (codingTask == null) {
            context.append("Coding task detail: Not available.\n");
            return;
        }

        context.append("Coding problem statement: ").append(orFallback(codingTask.getProblemStatement())).append('\n');
        context.append("Coding starter code: ").append(orFallback(codingTask.getStarterCode())).append('\n');
    }

    private void appendResourceContext(StringBuilder context, SectionItem item) {
        ResourceContent resourceContent = resourceContentRepository.findByItemId(item.getId()).orElse(null);
        if (resourceContent == null) {
            context.append("Resource detail: Not available.\n");
            return;
        }

        context.append("Resource type: ").append(resourceContent.getResourceType() != null
                ? resourceContent.getResourceType().name()
                : "UNKNOWN").append('\n');
    }

    private void appendQuizContext(StringBuilder context, SectionItem item) {
        Quiz quiz = quizRepository.findByItemId(item.getId()).orElse(null);
        if (quiz == null) {
            context.append("Quiz detail: Not available.\n");
            return;
        }

        context.append("Quiz passing score percentage: ")
                .append(quiz.getPassingScorePercentage() != null ? quiz.getPassingScorePercentage() : "Not set")
                .append('\n');
        context.append("Quiz max attempts: ")
                .append(quiz.getMaxAttempts() != null ? quiz.getMaxAttempts() : "Unlimited")
                .append('\n');
        context.append("Quiz time limit seconds: ")
                .append(quiz.getTimeLimitSeconds() != null ? quiz.getTimeLimitSeconds() : "Unlimited")
                .append('\n');
    }

    private String orFallback(String value) {
        if (value == null || value.isBlank()) {
            return "Not available";
        }
        return value.trim();
    }
}
