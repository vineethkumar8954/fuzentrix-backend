package com.fuzentrix.backend.service.student;

import com.fuzentrix.backend.dto.response.student.ProgressResult;
import com.fuzentrix.backend.dto.response.student.ResourceCompletionResponse;
import com.fuzentrix.backend.entity.Enrollment;
import com.fuzentrix.backend.entity.SectionItem;
import com.fuzentrix.backend.entity.StudentProgress;
import com.fuzentrix.backend.enums.ItemType;
import com.fuzentrix.backend.enums.ProgressStatus;
import com.fuzentrix.backend.exception.BadRequestException;
import com.fuzentrix.backend.exception.UnauthorizedException;
import com.fuzentrix.backend.repository.StudentProgressRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class ResourceProgressService {

    private final StudentProgressRepository progressRepository;
    private final ProgressRecalculationService progressRecalcService;
    private final StudentItemService itemService;

    @Transactional
    public ResourceCompletionResponse markComplete(UUID courseId, Long itemId, UUID userId) {

        Enrollment enrollment = itemService.requireActiveEnrollment(userId, courseId);
        SectionItem item = requireResourceItem(itemId, courseId);
        requireItemUnlocked(enrollment, item, courseId);

        StudentProgress progress = progressRepository
                .findByEnrollmentIdAndItemId(enrollment.getId(), itemId)
                .orElseGet(() -> StudentProgress.builder()
                        .enrollment(enrollment)
                        .item(item)
                        .startedAt(OffsetDateTime.now())
                        .build());

        boolean wasAlreadyCompleted = progress.getStatus() == ProgressStatus.COMPLETED;

        progress.setStatus(ProgressStatus.COMPLETED);
        progress.setCompletedAt(OffsetDateTime.now());
        progress.setCompletionSource("RESOURCE_MARKED");
        progressRepository.save(progress);

        enrollment.setLastAccessedAt(OffsetDateTime.now());

        ProgressResult result = progressRecalcService.onItemCompleted(enrollment, item, wasAlreadyCompleted);

        return ResourceCompletionResponse.builder()
                .itemId(itemId)
                .status(ProgressStatus.COMPLETED.name())
                .courseCompletionPercentage(result.getCourseCompletionPercentage())
                .newlyCompletedItem(result.isNewlyCompletedItem())
                .itemUnlocked(result.isItemUnlocked())
                .newlyUnlockedItemId(result.getNewlyUnlockedItemId())
                .build();
    }

    private SectionItem requireResourceItem(Long itemId, UUID courseId) {
        SectionItem item = itemService.requirePublishedItem(itemId, courseId);
        if (item.getItemType() != ItemType.RESOURCE) {
            throw new BadRequestException("Item is not a resource");
        }
        return item;
    }

    private void requireItemUnlocked(Enrollment enrollment, SectionItem item, UUID courseId) {
        if (!progressRecalcService.isItemUnlocked(enrollment, item, courseId)) {
            throw new UnauthorizedException("Item is locked");
        }
    }
}
