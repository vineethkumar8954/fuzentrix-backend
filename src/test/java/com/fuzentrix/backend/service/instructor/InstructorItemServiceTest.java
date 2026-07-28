package com.fuzentrix.backend.service.instructor;

import com.fuzentrix.backend.dto.request.UpdateItemRequest;
import com.fuzentrix.backend.dto.response.SectionItemResponse;
import com.fuzentrix.backend.entity.SectionItem;
import com.fuzentrix.backend.enums.ItemType;
import com.fuzentrix.backend.enums.PublishStatus;
import com.fuzentrix.backend.exception.BadRequestException;
import com.fuzentrix.backend.repository.CodingTaskRepository;
import com.fuzentrix.backend.repository.MediaAssetRepository;
import com.fuzentrix.backend.repository.QuizRepository;
import com.fuzentrix.backend.repository.ResourceContentRepository;
import com.fuzentrix.backend.repository.ReviewLogRepository;
import com.fuzentrix.backend.repository.SectionItemRepository;
import com.fuzentrix.backend.repository.StudentProgressRepository;
import com.fuzentrix.backend.repository.VideoContentRepository;
import com.fuzentrix.backend.security.CourseAuthorizationHelper;
import com.fuzentrix.backend.security.ResourceOwnershipValidator;
import com.fuzentrix.backend.service.CourseContentGuard;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InstructorItemServiceTest {

    @Mock
    private SectionItemRepository itemRepository;

    @Mock
    private VideoContentRepository videoContentRepository;

    @Mock
    private ResourceContentRepository resourceContentRepository;

    @Mock
    private QuizRepository quizRepository;

    @Mock
    private CodingTaskRepository codingTaskRepository;

    @Mock
    private MediaAssetRepository mediaAssetRepository;

    @Mock
    private ReviewLogRepository reviewLogRepository;

    @Mock
    private StudentProgressRepository progressRepository;

    @Mock
    private CourseAuthorizationHelper authHelper;

    @Mock
    private ResourceOwnershipValidator resourceValidator;

    @Mock
    private CourseContentGuard contentGuard;

    @Mock
    private com.fuzentrix.backend.repository.UserRepository userRepository;

    @Test
    void updateItemAllowsPublishedVideoPreviewToggleWithoutMutabilityGuard() {
        UUID courseId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        SectionItem video = item(10L, ItemType.VIDEO, PublishStatus.PUBLISHED, false);
        UpdateItemRequest request = new UpdateItemRequest();
        request.setPreviewEnabled(true);
        InstructorItemService service = service();

        when(resourceValidator.validateItem(10L, courseId)).thenReturn(video);
        when(itemRepository.save(video)).thenReturn(video);

        SectionItemResponse response = service.updateItem(courseId, 10L, request, userId);

        assertThat(video.getPreviewEnabled()).isTrue();
        assertThat(response.getPreviewEnabled()).isTrue();
        verify(contentGuard, never()).assertItemMutable(any());
    }

    @Test
    void updateItemAllowsPublishedResourcePreviewToggleWithoutMutabilityGuard() {
        UUID courseId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        SectionItem resource = item(10L, ItemType.RESOURCE, PublishStatus.PUBLISHED, false);
        UpdateItemRequest request = new UpdateItemRequest();
        request.setPreviewEnabled(true);
        InstructorItemService service = service();

        when(resourceValidator.validateItem(10L, courseId)).thenReturn(resource);
        when(itemRepository.save(resource)).thenReturn(resource);

        SectionItemResponse response = service.updateItem(courseId, 10L, request, userId);

        assertThat(resource.getPreviewEnabled()).isTrue();
        assertThat(response.getPreviewEnabled()).isTrue();
        verify(contentGuard, never()).assertItemMutable(any());
    }

    @Test
    void updateItemRejectsQuizPreviewToggle() {
        UUID courseId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        SectionItem quiz = item(10L, ItemType.QUIZ, PublishStatus.DRAFT, false);
        UpdateItemRequest request = new UpdateItemRequest();
        request.setPreviewEnabled(true);
        InstructorItemService service = service();

        when(resourceValidator.validateItem(10L, courseId)).thenReturn(quiz);

        assertThatThrownBy(() -> service.updateItem(courseId, 10L, request, userId))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("Preview is only supported for VIDEO and RESOURCE items");
        verify(itemRepository, never()).save(any());
        verify(contentGuard, never()).assertItemMutable(any());
    }

    @Test
    void updateItemRejectsCodingTaskPreviewToggle() {
        UUID courseId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        SectionItem codingTask = item(10L, ItemType.CODING_TASK, PublishStatus.DRAFT, false);
        UpdateItemRequest request = new UpdateItemRequest();
        request.setPreviewEnabled(true);
        InstructorItemService service = service();

        when(resourceValidator.validateItem(10L, courseId)).thenReturn(codingTask);

        assertThatThrownBy(() -> service.updateItem(courseId, 10L, request, userId))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("Preview is only supported for VIDEO and RESOURCE items");
        verify(itemRepository, never()).save(any());
        verify(contentGuard, never()).assertItemMutable(any());
    }

    private InstructorItemService service() {
        return new InstructorItemService(
                itemRepository,
                videoContentRepository,
                resourceContentRepository,
                quizRepository,
                codingTaskRepository,
                mediaAssetRepository,
                reviewLogRepository,
                progressRepository,
                authHelper,
                resourceValidator,
                contentGuard,
                userRepository);
    }

    private SectionItem item(Long id, ItemType itemType, PublishStatus status, boolean previewEnabled) {
        return SectionItem.builder()
                .id(id)
                .title("Item")
                .itemType(itemType)
                .status(status)
                .previewEnabled(previewEnabled)
                .build();
    }
}
