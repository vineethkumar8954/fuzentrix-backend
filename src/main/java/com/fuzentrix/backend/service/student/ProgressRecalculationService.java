package com.fuzentrix.backend.service.student;

import com.fuzentrix.backend.dto.response.student.ProgressResult;
import com.fuzentrix.backend.entity.Enrollment;
import com.fuzentrix.backend.entity.SectionItem;
import com.fuzentrix.backend.entity.StudentProgress;
import com.fuzentrix.backend.enums.ContentReleaseTrack;
import com.fuzentrix.backend.enums.CourseUnlockStrategy;
import com.fuzentrix.backend.enums.EnrollmentStatus;
import com.fuzentrix.backend.enums.ItemType;
import com.fuzentrix.backend.enums.ProgressStatus;
import com.fuzentrix.backend.enums.PublishStatus;
import com.fuzentrix.backend.repository.EnrollmentRepository;
import com.fuzentrix.backend.repository.SectionItemRepository;
import com.fuzentrix.backend.repository.StudentProgressRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class ProgressRecalculationService {

    private static final List<ContentReleaseTrack> ANNOUNCED_TRACKS =
            List.of(ContentReleaseTrack.ANNOUNCED);

    private final EnrollmentRepository enrollmentRepository;
    private final StudentProgressRepository progressRepository;
    private final SectionItemRepository itemRepository;

    /**
     * Called from every progress write path (video heartbeat, resource complete, quiz submit).
     * Always saves the enrollment. Increments completedItemsCount and evaluates sequential unlock
     * only when wasAlreadyCompleted=false.
     *
     * @param wasAlreadyCompleted true if item was COMPLETED before this write — prevents double-counting;
     *                            pass true for non-completion heartbeats
     */
    @Transactional
    public ProgressResult onItemCompleted(
            Enrollment enrollment,
            SectionItem completedItem,
            boolean wasAlreadyCompleted) {

        UUID courseId = enrollment.getCourse().getId();
        boolean newlyCompleted = !wasAlreadyCompleted;

        if (newlyCompleted && completedItem.getItemType() != ItemType.CODING_TASK) {
            enrollment.setCompletedItemsCount(enrollment.getCompletedItemsCount() + 1);
        }

        int total = itemRepository.countTotalCompletableItems(
                courseId, PublishStatus.PUBLISHED, ItemType.CODING_TASK, ANNOUNCED_TRACKS);
        int completionPercentage = computePercentage(enrollment.getCompletedItemsCount(), total);

        if (total > 0 && enrollment.getCompletedItemsCount() >= total) {
            if (enrollment.getCompletedAt() == null) {
                enrollment.setCompletedAt(OffsetDateTime.now());
            }
            enrollment.setStatus(EnrollmentStatus.COMPLETED);
        } else if (enrollment.getStatus() == EnrollmentStatus.COMPLETED) {
            enrollment.setStatus(EnrollmentStatus.ACTIVE);
            enrollment.setCompletedAt(null);
        }

        Long newlyUnlockedItemId = null;
        boolean itemUnlocked = false;

        if (newlyCompleted && enrollment.getCourse().getUnlockStrategy() == CourseUnlockStrategy.SEQUENTIAL) {
            newlyUnlockedItemId = findNextUnlockedItem(enrollment, completedItem, courseId);
            itemUnlocked = newlyUnlockedItemId != null;
        }

        enrollmentRepository.save(enrollment);

        return ProgressResult.builder()
                .newlyCompletedItem(newlyCompleted)
                .itemUnlocked(itemUnlocked)
                .newlyUnlockedItemId(newlyUnlockedItemId)
                .courseCompletionPercentage(completionPercentage)
                .build();
    }

    @Transactional
    public void touchLastAccessed(Enrollment enrollment) {
        enrollment.setLastAccessedAt(OffsetDateTime.now());
        enrollmentRepository.save(enrollment);
    }

    public boolean isItemUnlocked(Enrollment enrollment, SectionItem targetItem, UUID courseId) {
        // Date-lock check must come first — applies even in OPEN_ALL courses
        OffsetDateTime now = OffsetDateTime.now();
        if (targetItem.getAvailableAt() != null && targetItem.getAvailableAt().isAfter(now)) {
            return false;
        }

        if (enrollment.getCourse().getUnlockStrategy() == CourseUnlockStrategy.OPEN_ALL) {
            return true;
        }

        // CODING_TASK items are always accessible — transparent to the unlock sequence.
        if (targetItem.getItemType() == ItemType.CODING_TASK) {
            return true;
        }

        List<SectionItem> orderedItems = itemRepository.findAvailablePublishedItemsForCourse(
                courseId, PublishStatus.PUBLISHED, now);
        if (orderedItems.isEmpty()) return false;

        if (orderedItems.get(0).getId().equals(targetItem.getId())) return true;

        Map<Long, ProgressStatus> progressMap = progressRepository
                .findAllByEnrollmentId(enrollment.getId())
                .stream()
                .collect(Collectors.toMap(sp -> sp.getItem().getId(), StudentProgress::getStatus));

        // Already completed → always accessible regardless of new items inserted before it.
        if (progressMap.getOrDefault(targetItem.getId(), ProgressStatus.NOT_STARTED) == ProgressStatus.COMPLETED) {
            return true;
        }

        int targetIdx = -1;
        for (int i = 0; i < orderedItems.size(); i++) {
            if (orderedItems.get(i).getId().equals(targetItem.getId())) {
                targetIdx = i;
                break;
            }
        }
        if (targetIdx < 0) return false;

        // SEQUENTIAL: item is unlocked when its immediate non-CODING_TASK predecessor is completed.
        for (int i = targetIdx - 1; i >= 0; i--) {
            SectionItem prev = orderedItems.get(i);
            if (prev.getItemType() == ItemType.CODING_TASK) continue;
            return progressMap.getOrDefault(prev.getId(), ProgressStatus.NOT_STARTED) == ProgressStatus.COMPLETED;
        }
        return true;
    }

    public int computePercentage(int completedCount, int total) {
        if (total == 0) return 0;
        return (int) Math.floor((double) completedCount / total * 100);
    }

    public Long findNextItemId(Enrollment enrollment, UUID courseId) {
        OffsetDateTime now = OffsetDateTime.now();
        List<SectionItem> orderedItems = itemRepository.findAvailablePublishedItemsForCourse(
                courseId, PublishStatus.PUBLISHED, now);
        if (orderedItems.isEmpty()) return null;

        Map<Long, ProgressStatus> progressMap = progressRepository
                .findAllByEnrollmentId(enrollment.getId())
                .stream()
                .collect(Collectors.toMap(
                        sp -> sp.getItem().getId(),
                        StudentProgress::getStatus
                ));

        if (enrollment.getCourse().getUnlockStrategy() == CourseUnlockStrategy.OPEN_ALL) {
            return orderedItems.stream()
                    .filter(si -> si.getItemType() != ItemType.CODING_TASK)
                    .filter(si -> progressMap.getOrDefault(si.getId(), ProgressStatus.NOT_STARTED) != ProgressStatus.COMPLETED)
                    .map(SectionItem::getId)
                    .findFirst()
                    .orElse(null);
        }

        // SEQUENTIAL: first incomplete non-coding-task item where all non-coding-task predecessors are COMPLETED
        for (int i = 0; i < orderedItems.size(); i++) {
            SectionItem item = orderedItems.get(i);
            if (item.getItemType() == ItemType.CODING_TASK) continue;
            ProgressStatus status = progressMap.getOrDefault(item.getId(), ProgressStatus.NOT_STARTED);
            if (status != ProgressStatus.COMPLETED) {
                boolean unlocked = (i == 0) || allPreviousCompleted(orderedItems, progressMap, i);
                if (unlocked) return item.getId();
                else return null;
            }
        }
        return null;
    }

    private Long findNextUnlockedItem(Enrollment enrollment, SectionItem completedItem, UUID courseId) {
        OffsetDateTime now = OffsetDateTime.now();
        List<SectionItem> orderedItems = itemRepository.findAvailablePublishedItemsForCourse(
                courseId, PublishStatus.PUBLISHED, now);
        if (orderedItems.isEmpty()) return null;

        int idx = -1;
        for (int i = 0; i < orderedItems.size(); i++) {
            if (orderedItems.get(i).getId().equals(completedItem.getId())) {
                idx = i;
                break;
            }
        }

        if (idx < 0) return null;
        for (int i = idx + 1; i < orderedItems.size(); i++) {
            if (orderedItems.get(i).getItemType() != ItemType.CODING_TASK) {
                return orderedItems.get(i).getId();
            }
        }
        return null;
    }

    private boolean allPreviousCompleted(List<SectionItem> items, Map<Long, ProgressStatus> progressMap, int upToIndex) {
        for (int i = 0; i < upToIndex; i++) {
            if (items.get(i).getItemType() == ItemType.CODING_TASK) continue;
            if (progressMap.getOrDefault(items.get(i).getId(), ProgressStatus.NOT_STARTED) != ProgressStatus.COMPLETED) {
                return false;
            }
        }
        return true;
    }
}
