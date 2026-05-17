package com.fuzentrix.backend.service.student;

import com.fuzentrix.backend.dto.request.student.VideoProgressRequest;
import com.fuzentrix.backend.dto.response.student.ProgressResult;
import com.fuzentrix.backend.dto.response.student.VideoProgressResponse;
import com.fuzentrix.backend.entity.Enrollment;
import com.fuzentrix.backend.entity.SectionItem;
import com.fuzentrix.backend.entity.StudentProgress;
import com.fuzentrix.backend.entity.VideoContent;
import com.fuzentrix.backend.enums.*;
import com.fuzentrix.backend.exception.BadRequestException;
import com.fuzentrix.backend.exception.ResourceNotFoundException;
import com.fuzentrix.backend.exception.UnauthorizedException;
import com.fuzentrix.backend.repository.StudentProgressRepository;
import com.fuzentrix.backend.repository.VideoContentRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class VideoProgressService {

    private final StudentProgressRepository progressRepository;
    private final VideoContentRepository videoContentRepository;
    private final ProgressRecalculationService progressRecalcService;
    private final StudentItemService itemService;

    @Transactional
    public VideoProgressResponse recordHeartbeat(
            UUID courseId, Long itemId, UUID userId, VideoProgressRequest req) {

        Enrollment enrollment = itemService.requireActiveEnrollment(userId, courseId);
        SectionItem item = requireVideoItem(itemId, courseId);
        requireItemUnlocked(enrollment, item, courseId);

        VideoContent videoContent = videoContentRepository.findByItemId(itemId)
                .orElseThrow(() -> new ResourceNotFoundException("Video content not found"));

        Long durationSeconds = videoContent.getDurationSeconds();

        StudentProgress progress = progressRepository
                .findByEnrollmentIdAndItemId(enrollment.getId(), itemId)
                .orElseGet(() -> StudentProgress.builder()
                        .enrollment(enrollment)
                        .item(item)
                        .status(ProgressStatus.IN_PROGRESS)
                        .startedAt(OffsetDateTime.now())
                        .build());

        boolean wasAlreadyCompleted = progress.getStatus() == ProgressStatus.COMPLETED;

        int positionSeconds = req.getPositionSeconds();
        PlayerEvent event = req.getPlayerEvent();

        progress.setLastWatchedPositionSeconds(positionSeconds);
        progress.setLastInteractionAt(OffsetDateTime.now());

        int newHighest = Math.max(
                progress.getHighestWatchedPositionSeconds() != null
                        ? progress.getHighestWatchedPositionSeconds() : 0,
                positionSeconds);
        progress.setHighestWatchedPositionSeconds(newHighest);

        if (event == PlayerEvent.HEARTBEAT || event == PlayerEvent.PAUSE || event == PlayerEvent.ENDED) {
            int delta = req.getDeltaSeconds() != null ? req.getDeltaSeconds() : 0;
            int current = progress.getWatchedSecondsTotal() != null ? progress.getWatchedSecondsTotal() : 0;
            progress.setWatchedSecondsTotal(current + delta);
        }

        if (progress.getStatus() == ProgressStatus.NOT_STARTED) {
            progress.setStatus(ProgressStatus.IN_PROGRESS);
        }

        boolean justCompleted = false;
        if (!wasAlreadyCompleted) {
            if (event == PlayerEvent.ENDED) {
                progress.setStatus(ProgressStatus.COMPLETED);
                progress.setCompletedAt(OffsetDateTime.now());
                progress.setCompletionSource("VIDEO_THRESHOLD");
                justCompleted = true;
            } else if (event == PlayerEvent.HEARTBEAT || event == PlayerEvent.PAUSE) {
                if (durationSeconds != null && durationSeconds > 0) {
                    boolean completedByRatio = (double) newHighest / durationSeconds >= 0.90;
                    boolean completedByTail  = (durationSeconds - newHighest) <= 30;
                    if (completedByRatio || completedByTail) {
                        progress.setStatus(ProgressStatus.COMPLETED);
                        progress.setCompletedAt(OffsetDateTime.now());
                        progress.setCompletionSource("VIDEO_THRESHOLD");
                        justCompleted = true;
                    }
                }
            }
        }

        progressRepository.save(progress);

        enrollment.setLastAccessedAt(OffsetDateTime.now());

        // wasAlreadyCompleted = !justCompleted — prevents double-counting on non-completion heartbeats
        ProgressResult result = progressRecalcService.onItemCompleted(enrollment, item, !justCompleted);

        int watchPercentage = 0;
        if (durationSeconds != null && durationSeconds > 0) {
            watchPercentage = (int) Math.floor((double) newHighest / durationSeconds * 100);
        }

        return VideoProgressResponse.builder()
                .itemId(itemId)
                .status(progress.getStatus().name())
                .resumePositionSeconds(positionSeconds)
                .watchPercentage(watchPercentage)
                .courseCompletionPercentage(result.getCourseCompletionPercentage())
                .newlyCompletedItem(result.isNewlyCompletedItem())
                .itemUnlocked(result.isItemUnlocked())
                .newlyUnlockedItemId(result.getNewlyUnlockedItemId())
                .build();
    }

    private SectionItem requireVideoItem(Long itemId, UUID courseId) {
        SectionItem item = itemService.requirePublishedItem(itemId, courseId);
        if (item.getItemType() != ItemType.VIDEO) {
            throw new BadRequestException("Item is not a video");
        }
        return item;
    }

    private void requireItemUnlocked(Enrollment enrollment, SectionItem item, UUID courseId) {
        if (!progressRecalcService.isItemUnlocked(enrollment, item, courseId)) {
            throw new UnauthorizedException("Item is locked");
        }
    }
}
