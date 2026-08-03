package com.fuzentrix.backend.service;

import com.fuzentrix.backend.dto.request.CreateSectionRequest;
import com.fuzentrix.backend.dto.response.admin.AdminSectionDeletionQueueResponse;
import com.fuzentrix.backend.entity.Course;
import com.fuzentrix.backend.entity.CourseSection;
import com.fuzentrix.backend.entity.User;
import com.fuzentrix.backend.enums.PublishStatus;
import com.fuzentrix.backend.repository.CourseRepository;
import com.fuzentrix.backend.repository.UserRepository;
import com.fuzentrix.backend.service.admin.AdminCourseService;
import com.fuzentrix.backend.service.instructor.InstructorSectionService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Transactional
public class SectionDeletionReviewTest {

    @Autowired
    private InstructorSectionService instructorSectionService;

    @Autowired
    private AdminCourseService adminCourseService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private CourseRepository courseRepository;

    @Autowired
    private com.fuzentrix.backend.repository.CourseSectionRepository courseSectionRepository;

    @Autowired
    private com.fuzentrix.backend.repository.SectionItemRepository itemRepository;

    @Autowired
    private jakarta.persistence.EntityManager entityManager;

    @Test
    void testSectionDeletionQueueFlow() {
        // Create user/author
        User author = User.builder()
                .email("test-author-" + System.currentTimeMillis() + "@example.com")
                .passwordHash("hash")
                .publicUserId("auth" + (System.currentTimeMillis() % 1000000))
                .build();
        userRepository.save(author);

        // Create course
        Course course = Course.builder()
                .title("Test Course")
                .author(author)
                .status(PublishStatus.DRAFT)
                .build();
        courseRepository.save(course);

        // Create section using service
        CreateSectionRequest req = new CreateSectionRequest();
        req.setTitle("Test Section");
        req.setDescription("Test Desc");
        var secResp = instructorSectionService.createSection(course.getId(), req, author.getId());

        // Add a published item manually so that the section deletion goes to the review queue
        com.fuzentrix.backend.entity.SectionItem item = com.fuzentrix.backend.entity.SectionItem.builder()
                .section(courseSectionRepository.findById(secResp.getId()).get())
                .title("Test Item")
                .itemType(com.fuzentrix.backend.enums.ItemType.VIDEO)
                .status(PublishStatus.PUBLISHED)
                .sortOrder(1)
                .build();
        // Save item
        itemRepository.save(item);
        entityManager.flush();
        entityManager.clear();

        // Delete section using service
        instructorSectionService.deleteSection(course.getId(), secResp.getId(), author.getId());

        // Get deletion queue
        List<AdminSectionDeletionQueueResponse> queue = adminCourseService.getSectionDeletionQueue();

        assertThat(queue).isNotEmpty();
        assertThat(queue).anyMatch(q -> q.getSectionId().equals(secResp.getId()) && "Test Section".equals(q.getSectionTitle()));
    }
}
