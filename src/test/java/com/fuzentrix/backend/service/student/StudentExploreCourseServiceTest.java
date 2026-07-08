package com.fuzentrix.backend.service.student;

import com.fuzentrix.backend.dto.response.student.ExploreCourseOutlineResponse;
import com.fuzentrix.backend.dto.response.student.ResourceAccessResponse;
import com.fuzentrix.backend.entity.Course;
import com.fuzentrix.backend.entity.CourseSection;
import com.fuzentrix.backend.entity.SectionItem;
import com.fuzentrix.backend.enums.ItemType;
import com.fuzentrix.backend.enums.PublishStatus;
import com.fuzentrix.backend.enums.ResourceType;
import com.fuzentrix.backend.exception.BadRequestException;
import com.fuzentrix.backend.exception.ForbiddenException;
import com.fuzentrix.backend.exception.ResourceNotFoundException;
import com.fuzentrix.backend.repository.CourseRepository;
import com.fuzentrix.backend.repository.EnrollmentRepository;
import com.fuzentrix.backend.repository.SectionItemRepository;
import com.fuzentrix.backend.service.S3StorageService;
import com.fuzentrix.backend.service.admin.ContentPreviewHelper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class StudentExploreCourseServiceTest {

    @Mock
    private CourseRepository courseRepository;

    @Mock
    private EnrollmentRepository enrollmentRepository;

    @Mock
    private SectionItemRepository itemRepository;

    @Mock
    private S3StorageService storageService;

    @Mock
    private ContentPreviewHelper contentPreviewHelper;

    @Test
    void getExploreResourceAccessAllowsVisiblePreviewEnabledResource() {
        UUID courseId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        SectionItem resource = item(10L, ItemType.RESOURCE, true);
        StudentExploreCourseService service = service();

        when(courseRepository.findByIdAndIsDeletedFalse(courseId)).thenReturn(Optional.of(publishedCourse(courseId)));
        when(enrollmentRepository.findByUserIdAndCourseId(userId, courseId)).thenReturn(Optional.empty());
        when(itemRepository.findExploreVisiblePublishedItem(
                eq(courseId), eq(10L), eq(PublishStatus.PUBLISHED), any(OffsetDateTime.class)))
                .thenReturn(Optional.of(resource));
        when(contentPreviewHelper.buildResourcePreview(resource))
                .thenReturn(new ContentPreviewHelper.ResourcePreviewResult(
                        ResourceType.PDF, "https://cdn.example/resource.pdf", OffsetDateTime.now().plusMinutes(15)));

        ResourceAccessResponse response = service.getExploreResourceAccess(courseId, 10L, userId);

        assertThat(response.getResourceUrl()).isEqualTo("https://cdn.example/resource.pdf");
        assertThat(response.getResourceType()).isEqualTo(ResourceType.PDF);
    }

    @Test
    void getExploreResourceAccessHidesItemsThatAreNotExploreVisible() {
        UUID courseId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        StudentExploreCourseService service = service();

        when(courseRepository.findByIdAndIsDeletedFalse(courseId)).thenReturn(Optional.of(publishedCourse(courseId)));
        when(enrollmentRepository.findByUserIdAndCourseId(userId, courseId)).thenReturn(Optional.empty());
        when(itemRepository.findExploreVisiblePublishedItem(
                eq(courseId), eq(10L), eq(PublishStatus.PUBLISHED), any(OffsetDateTime.class)))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getExploreResourceAccess(courseId, 10L, userId))
                .isInstanceOf(ResourceNotFoundException.class);
        verify(contentPreviewHelper, never()).buildResourcePreview(any());
    }

    @Test
    void getExploreResourceAccessRejectsVisibleResourceWhenPreviewDisabled() {
        UUID courseId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        StudentExploreCourseService service = service();

        when(courseRepository.findByIdAndIsDeletedFalse(courseId)).thenReturn(Optional.of(publishedCourse(courseId)));
        when(enrollmentRepository.findByUserIdAndCourseId(userId, courseId)).thenReturn(Optional.empty());
        when(itemRepository.findExploreVisiblePublishedItem(
                eq(courseId), eq(10L), eq(PublishStatus.PUBLISHED), any(OffsetDateTime.class)))
                .thenReturn(Optional.of(item(10L, ItemType.RESOURCE, false)));

        assertThatThrownBy(() -> service.getExploreResourceAccess(courseId, 10L, userId))
                .isInstanceOf(ForbiddenException.class);
    }

    @Test
    void getExploreStreamUrlRejectsVisibleWrongItemType() {
        UUID courseId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        StudentExploreCourseService service = service();

        when(courseRepository.findByIdAndIsDeletedFalse(courseId)).thenReturn(Optional.of(publishedCourse(courseId)));
        when(enrollmentRepository.findByUserIdAndCourseId(userId, courseId)).thenReturn(Optional.empty());
        when(itemRepository.findExploreVisiblePublishedItem(
                eq(courseId), eq(10L), eq(PublishStatus.PUBLISHED), any(OffsetDateTime.class)))
                .thenReturn(Optional.of(item(10L, ItemType.RESOURCE, true)));

        assertThatThrownBy(() -> service.getExploreStreamUrl(courseId, 10L, userId))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void getExploreCourseOutlineDoesNotExposePreviewEnabledForUnsupportedItemTypes() {
        UUID courseId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        Course course = publishedCourse(courseId);
        CourseSection section = CourseSection.builder()
                .id(7L)
                .course(course)
                .title("Section")
                .status(PublishStatus.PUBLISHED)
                .isDeleted(false)
                .build();
        SectionItem quiz = SectionItem.builder()
                .id(99L)
                .section(section)
                .title("Quiz")
                .itemType(ItemType.QUIZ)
                .status(PublishStatus.PUBLISHED)
                .previewEnabled(true)
                .build();
        StudentExploreCourseService service = service();

        when(courseRepository.findByIdAndIsDeletedFalse(courseId)).thenReturn(Optional.of(course));
        when(enrollmentRepository.findByUserIdAndCourseId(userId, courseId)).thenReturn(Optional.empty());
        when(itemRepository.findAvailablePublishedItemsForCourse(
                eq(courseId), eq(PublishStatus.PUBLISHED), any(OffsetDateTime.class)))
                .thenReturn(List.of(quiz));

        ExploreCourseOutlineResponse response = service.getExploreCourseOutline(courseId, userId);

        assertThat(response.getSections()).hasSize(1);
        assertThat(response.getSections().get(0).getItems()).hasSize(1);
        assertThat(response.getSections().get(0).getItems().get(0).isPreviewEnabled()).isFalse();
        assertThat(response.getSections().get(0).getItems().get(0).isLocked()).isTrue();
    }

    private StudentExploreCourseService service() {
        return new StudentExploreCourseService(
                courseRepository,
                enrollmentRepository,
                itemRepository,
                storageService,
                contentPreviewHelper);
    }

    private Course publishedCourse(UUID courseId) {
        return Course.builder()
                .id(courseId)
                .title("Course")
                .status(PublishStatus.PUBLISHED)
                .isDeleted(false)
                .build();
    }

    private SectionItem item(Long itemId, ItemType itemType, boolean previewEnabled) {
        return SectionItem.builder()
                .id(itemId)
                .title("Item")
                .itemType(itemType)
                .status(PublishStatus.PUBLISHED)
                .previewEnabled(previewEnabled)
                .build();
    }
}
