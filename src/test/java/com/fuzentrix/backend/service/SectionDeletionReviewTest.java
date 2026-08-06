package com.fuzentrix.backend.service;

import com.fuzentrix.backend.dto.response.admin.AdminSectionDeletionQueueResponse;
import com.fuzentrix.backend.entity.Course;
import com.fuzentrix.backend.entity.CourseSection;
import com.fuzentrix.backend.entity.SectionItem;
import com.fuzentrix.backend.entity.User;
import com.fuzentrix.backend.enums.ItemType;
import com.fuzentrix.backend.enums.PublishStatus;
import com.fuzentrix.backend.repository.CourseRepository;
import com.fuzentrix.backend.repository.CourseSectionRepository;
import com.fuzentrix.backend.repository.EnrollmentRepository;
import com.fuzentrix.backend.repository.ReviewLogRepository;
import com.fuzentrix.backend.repository.SectionItemRepository;
import com.fuzentrix.backend.repository.UserRepository;
import com.fuzentrix.backend.security.CourseAuthorizationHelper;
import com.fuzentrix.backend.security.ResourceOwnershipValidator;
import com.fuzentrix.backend.service.admin.AdminAuditLogService;
import com.fuzentrix.backend.service.admin.AdminCourseService;
import com.fuzentrix.backend.service.instructor.InstructorSectionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SectionDeletionReviewTest {

    @Mock
    private CourseRepository courseRepository;

    @Mock
    private CourseSectionRepository sectionRepository;

    @Mock
    private SectionItemRepository itemRepository;

    @Mock
    private ReviewLogRepository reviewLogRepository;

    @Mock
    private EnrollmentRepository enrollmentRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private AdminAuditLogService auditLogService;

    @Mock
    private CourseAuthorizationHelper authorizationHelper;

    @Mock
    private ResourceOwnershipValidator ownershipValidator;

    private InstructorSectionService instructorSectionService;
    private AdminCourseService adminCourseService;

    @BeforeEach
    void setUp() {
        instructorSectionService = new InstructorSectionService(
                sectionRepository,
                itemRepository,
                authorizationHelper,
                ownershipValidator);
        adminCourseService = new AdminCourseService(
                courseRepository,
                sectionRepository,
                itemRepository,
                reviewLogRepository,
                enrollmentRepository,
                userRepository,
                auditLogService);
    }

    @Test
    void publishedSectionDeletionAppearsInAdminReviewQueue() {
        UUID authorId = UUID.randomUUID();
        UUID courseId = UUID.randomUUID();
        User author = User.builder()
                .id(authorId)
                .email("author@example.com")
                .passwordHash("hash")
                .publicUserId("AUTH000001")
                .build();
        Course course = Course.builder()
                .id(courseId)
                .title("Test Course")
                .author(author)
                .status(PublishStatus.DRAFT)
                .build();
        CourseSection section = CourseSection.builder()
                .id(10L)
                .course(course)
                .title("Test Section")
                .sortOrder(1)
                .status(PublishStatus.DRAFT)
                .build();
        SectionItem publishedItem = SectionItem.builder()
                .id(20L)
                .section(section)
                .title("Test Item")
                .itemType(ItemType.VIDEO)
                .status(PublishStatus.PUBLISHED)
                .sortOrder(1)
                .build();
        section.setItems(List.of(publishedItem));

        when(authorizationHelper.loadAndAuthorize(courseId, authorId)).thenReturn(course);
        when(ownershipValidator.validateSection(section.getId(), courseId)).thenReturn(section);
        when(sectionRepository.save(any(CourseSection.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(sectionRepository.findAllByStatusWithCourseAndAuthor(PublishStatus.PENDING_DELETE))
                .thenAnswer(invocation -> section.getStatus() == PublishStatus.PENDING_DELETE
                        ? List.of(section)
                        : List.of());

        instructorSectionService.deleteSection(courseId, section.getId(), authorId);
        List<AdminSectionDeletionQueueResponse> queue = adminCourseService.getSectionDeletionQueue();

        assertThat(section.getStatus()).isEqualTo(PublishStatus.PENDING_DELETE);
        assertThat(queue).singleElement().satisfies(entry -> {
            assertThat(entry.getSectionId()).isEqualTo(section.getId());
            assertThat(entry.getSectionTitle()).isEqualTo("Test Section");
            assertThat(entry.getCourseId()).isEqualTo(courseId);
            assertThat(entry.getAuthorFullName()).isEqualTo("author@example.com");
        });
        verify(itemRepository, never()).softDeleteBySectionId(any(), any(), any());
    }
}
