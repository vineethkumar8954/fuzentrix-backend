package com.fuzentrix.backend.ai.service;

import com.fuzentrix.backend.ai.model.CourseChatContext;
import com.fuzentrix.backend.ai.model.CourseChatItemContext;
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
import java.util.ArrayList;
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

        List<String> visibleSectionTitles = visibleItems.stream()
                .map(SectionItem::getSection)
                .distinct()
                .sorted(Comparator.comparingInt(CourseSection::getSortOrder))
                .map(section -> orFallback(section.getTitle()))
                .toList();

        boolean usedItemContext = false;
        CourseChatItemContext activeItem = null;
        if (itemId != null) {
            SectionItem selectedItem = resolveAccessibleItem(enrollment, courseId, itemId, visibleItems);
            if (selectedItem != null) {
                activeItem = buildItemContext(selectedItem);
                usedItemContext = true;
            }
        }

        return new CourseChatContext(
                orFallback(course.getTitle()),
                orFallback(course.getDescription()),
                visibleSectionTitles,
                activeItem,
                usedItemContext);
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

    private CourseChatItemContext buildItemContext(SectionItem item) {
        List<String> details = new ArrayList<>();
        switch (item.getItemType()) {
            case CODING_TASK -> appendCodingTaskContext(details, item);
            case RESOURCE -> appendResourceContext(details, item);
            case QUIZ -> appendQuizContext(details, item);
            case VIDEO -> details.add("Active lesson detail: Detailed lecture transcript/content is not available right now.");
        }
        return new CourseChatItemContext(
                orFallback(item.getTitle()),
                item.getItemType().name(),
                List.copyOf(details));
    }

    private void appendCodingTaskContext(List<String> details, SectionItem item) {
        CodingTask codingTask = codingTaskRepository.findByItemId(item.getId()).orElse(null);
        if (codingTask == null) {
            details.add("Coding task detail: Not available.");
            return;
        }

        details.add("Coding problem statement: " + orFallback(codingTask.getProblemStatement()));
        details.add("Coding starter code: " + orFallback(codingTask.getStarterCode()));
    }

    private void appendResourceContext(List<String> details, SectionItem item) {
        ResourceContent resourceContent = resourceContentRepository.findByItemId(item.getId()).orElse(null);
        if (resourceContent == null) {
            details.add("Resource detail: Not available.");
            return;
        }

        details.add("Resource type: " + (resourceContent.getResourceType() != null
                ? resourceContent.getResourceType().name()
                : "UNKNOWN"));
    }

    private void appendQuizContext(List<String> details, SectionItem item) {
        Quiz quiz = quizRepository.findByItemId(item.getId()).orElse(null);
        if (quiz == null) {
            details.add("Quiz detail: Not available.");
            return;
        }

        details.add("Quiz passing score percentage: "
                + (quiz.getPassingScorePercentage() != null ? quiz.getPassingScorePercentage() : "Not set"));
        details.add("Quiz max attempts: "
                + (quiz.getMaxAttempts() != null ? quiz.getMaxAttempts() : "Unlimited"));
        details.add("Quiz time limit seconds: "
                + (quiz.getTimeLimitSeconds() != null ? quiz.getTimeLimitSeconds() : "Unlimited"));
    }

    private String orFallback(String value) {
        if (value == null || value.isBlank()) {
            return "Not available";
        }
        return value.trim();
    }
}
