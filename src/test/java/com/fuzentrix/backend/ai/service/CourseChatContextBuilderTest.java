package com.fuzentrix.backend.ai.service;

import com.fuzentrix.backend.ai.model.CourseChatContext;
import com.fuzentrix.backend.entity.CodingTask;
import com.fuzentrix.backend.entity.Course;
import com.fuzentrix.backend.entity.CourseSection;
import com.fuzentrix.backend.entity.Enrollment;
import com.fuzentrix.backend.entity.SectionItem;
import com.fuzentrix.backend.entity.User;
import com.fuzentrix.backend.enums.ItemType;
import com.fuzentrix.backend.enums.PublishStatus;
import com.fuzentrix.backend.repository.CodingTaskRepository;
import com.fuzentrix.backend.repository.QuizRepository;
import com.fuzentrix.backend.repository.ResourceContentRepository;
import com.fuzentrix.backend.repository.SectionItemRepository;
import com.fuzentrix.backend.service.student.ProgressRecalculationService;
import com.fuzentrix.backend.service.student.StudentItemService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CourseChatContextBuilderTest {

    @Mock
    private StudentItemService studentItemService;

    @Mock
    private SectionItemRepository sectionItemRepository;

    @Mock
    private CodingTaskRepository codingTaskRepository;

    @Mock
    private QuizRepository quizRepository;

    @Mock
    private ResourceContentRepository resourceContentRepository;

    @Mock
    private ProgressRecalculationService progressRecalculationService;

    private CourseChatContextBuilder builder;

    @BeforeEach
    void setUp() {
        builder = new CourseChatContextBuilder(
                studentItemService,
                sectionItemRepository,
                codingTaskRepository,
                quizRepository,
                resourceContentRepository,
                progressRecalculationService);
    }

    @Test
    void buildIncludesCourseOnlyFieldsWhenItemIsAbsent() {
        UUID courseId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        Enrollment enrollment = enrollment(courseId);
        SectionItem item = sectionItem(enrollment.getCourse(), 11L, "Intro lesson", ItemType.VIDEO);

        when(studentItemService.requireActiveEnrollment(userId, courseId)).thenReturn(enrollment);
        when(sectionItemRepository.findVisibleItemsForCourse(courseId, PublishStatus.PUBLISHED, List.of(com.fuzentrix.backend.enums.ContentReleaseTrack.ANNOUNCED)))
                .thenReturn(List.of(item));

        CourseChatContext context = builder.build(courseId, userId, null);

        assertFalse(context.usedItemContext());
        assertTrue(context.renderPromptContext().contains("Course title: Data Structures"));
        assertTrue(context.renderPromptContext().contains("Visible course sections:"));
        assertTrue(context.renderPromptContext().contains("- Arrays"));
        verify(codingTaskRepository, never()).findByItemId(item.getId());
    }

    @Test
    void buildIncludesCodingTaskDetailsWhenItemIsAccessible() {
        UUID courseId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        Enrollment enrollment = enrollment(courseId);
        SectionItem item = sectionItem(enrollment.getCourse(), 21L, "Two Sum", ItemType.CODING_TASK);
        CodingTask codingTask = CodingTask.builder()
                .item(item)
                .problemStatement("Find two numbers that add to a target.")
                .starterCode("function twoSum(nums, target) {}")
                .build();

        when(studentItemService.requireActiveEnrollment(userId, courseId)).thenReturn(enrollment);
        when(sectionItemRepository.findVisibleItemsForCourse(courseId, PublishStatus.PUBLISHED, List.of(com.fuzentrix.backend.enums.ContentReleaseTrack.ANNOUNCED)))
                .thenReturn(List.of(item));
        when(progressRecalculationService.isItemUnlocked(enrollment, item, courseId)).thenReturn(true);
        when(codingTaskRepository.findByItemId(item.getId())).thenReturn(Optional.of(codingTask));

        CourseChatContext context = builder.build(courseId, userId, item.getId());

        assertTrue(context.usedItemContext());
        assertTrue(context.renderPromptContext().contains("Active lesson title: Two Sum"));
        assertTrue(context.renderPromptContext().contains("Coding problem statement: Find two numbers that add to a target."));
        assertTrue(context.renderPromptContext().contains("Coding starter code: function twoSum(nums, target) {}"));
    }

    @Test
    void buildFallsBackToCourseOnlyWhenItemIsInaccessible() {
        UUID courseId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        Enrollment enrollment = enrollment(courseId);
        SectionItem item = sectionItem(enrollment.getCourse(), 31L, "Hidden lesson", ItemType.QUIZ);

        when(studentItemService.requireActiveEnrollment(userId, courseId)).thenReturn(enrollment);
        when(sectionItemRepository.findVisibleItemsForCourse(courseId, PublishStatus.PUBLISHED, List.of(com.fuzentrix.backend.enums.ContentReleaseTrack.ANNOUNCED)))
                .thenReturn(List.of(item));
        when(progressRecalculationService.isItemUnlocked(enrollment, item, courseId)).thenReturn(false);

        CourseChatContext context = builder.build(courseId, userId, item.getId());

        assertFalse(context.usedItemContext());
        assertFalse(context.renderPromptContext().contains("Active lesson title: Hidden lesson"));
    }

    private Enrollment enrollment(UUID courseId) {
        User author = User.builder()
                .id(UUID.randomUUID())
                .email("author@example.com")
                .passwordHash("secret")
                .publicUserId("AUTH000001")
                .build();

        Course course = Course.builder()
                .id(courseId)
                .title("Data Structures")
                .description("Core data structures for interview prep.")
                .author(author)
                .status(PublishStatus.PUBLISHED)
                .build();

        User learner = User.builder()
                .id(UUID.randomUUID())
                .email("learner@example.com")
                .passwordHash("secret")
                .publicUserId("LEARN00001")
                .build();

        return Enrollment.builder()
                .id(UUID.randomUUID())
                .user(learner)
                .course(course)
                .build();
    }

    private SectionItem sectionItem(Course course, Long itemId, String title, ItemType itemType) {
        CourseSection section = CourseSection.builder()
                .id(101L)
                .course(course)
                .title("Arrays")
                .sortOrder(1)
                .status(PublishStatus.PUBLISHED)
                .build();

        return SectionItem.builder()
                .id(itemId)
                .section(section)
                .title(title)
                .itemType(itemType)
                .sortOrder(1)
                .status(PublishStatus.PUBLISHED)
                .isDeleted(false)
                .build();
    }
}
