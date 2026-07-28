package com.fuzentrix.backend.service.admin;

import com.fuzentrix.backend.dto.request.admin.AdminItemStatusRequest;
import com.fuzentrix.backend.dto.request.admin.AdminScheduleRequest;
import com.fuzentrix.backend.dto.response.admin.AdminItemReviewQueueResponse;
import com.fuzentrix.backend.dto.response.admin.AdminReviewHistoryItemResponse;
import com.fuzentrix.backend.entity.Course;
import com.fuzentrix.backend.entity.ReviewLog;
import com.fuzentrix.backend.entity.SectionItem;
import com.fuzentrix.backend.entity.User;
import com.fuzentrix.backend.entity.UserProfile;
import com.fuzentrix.backend.enums.ContentReleaseTrack;
import com.fuzentrix.backend.enums.PublishStatus;
import com.fuzentrix.backend.exception.BadRequestException;
import com.fuzentrix.backend.exception.ResourceNotFoundException;
import com.fuzentrix.backend.repository.ResourceContentRepository;
import com.fuzentrix.backend.repository.ReviewLogRepository;
import com.fuzentrix.backend.repository.SectionItemRepository;
import com.fuzentrix.backend.repository.UserRepository;
import com.fuzentrix.backend.repository.VideoContentRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class AdminItemReviewService {

    private final SectionItemRepository sectionItemRepository;
    private final ReviewLogRepository reviewLogRepository;
    private final UserRepository userRepository;
    private final VideoContentRepository videoContentRepository;
    private final ResourceContentRepository resourceContentRepository;
    private final AdminAuditLogService auditLogService;

    @Transactional(readOnly = true)
    public Page<AdminItemReviewQueueResponse> getItemReviewQueue(int page, int size, String sortDir) {
        Sort sort = sortDir.equalsIgnoreCase("desc")
                ? Sort.by("updatedAt").descending()
                : Sort.by("updatedAt").ascending();
        Pageable pageable = PageRequest.of(page, size, sort);
        return sectionItemRepository.findAllByStatus(PublishStatus.IN_REVIEW, pageable)
                .map(si -> {
                    Course course = si.getSection().getCourse();
                    User author = course.getAuthor();
                    UserProfile profile = author.getUserProfile();
                    return AdminItemReviewQueueResponse.builder()
                            .itemId(si.getId())
                            .sectionId(si.getSection().getId())
                            .itemTitle(si.getTitle())
                            .itemType(si.getItemType().name())
                            .courseId(course.getId())
                            .courseTitle(course.getTitle())
                            .authorId(author.getId())
                            .authorEmail(author.getEmail())
                            .authorFullName(profile != null ? profile.getFullName() : null)
                            .updatedAt(si.getUpdatedAt())
                            .contentReleaseTrack(si.getContentReleaseTrack().name())
                            .availableAt(si.getAvailableAt())
                            .previewEnabled(si.getPreviewEnabled())
                            .build();
                });
    }

    @Transactional(readOnly = true)
    public Page<AdminReviewHistoryItemResponse> getItemReviewHistory(Long itemId, int page, int size) {
        sectionItemRepository.findById(itemId)
                .orElseThrow(() -> new ResourceNotFoundException("Item not found"));
        Pageable pageable = PageRequest.of(page, size);
        Page<ReviewLog> logs = reviewLogRepository.findByItemIdOrderByCreatedAtDesc(itemId, pageable);

        Set<UUID> reviewerIds = logs.stream()
                .map(ReviewLog::getReviewerId)
                .collect(Collectors.toSet());
        Map<UUID, String> reviewerEmails = userRepository.findAllById(reviewerIds).stream()
                .collect(Collectors.toMap(User::getId, User::getEmail));

        return logs.map(rl -> AdminReviewHistoryItemResponse.builder()
                .reviewLogId(rl.getId())
                .reviewerId(rl.getReviewerId())
                .reviewerEmail(reviewerEmails.get(rl.getReviewerId()))
                .previousStatus(rl.getPreviousStatus() != null ? rl.getPreviousStatus().name() : null)
                .newStatus(rl.getNewStatus() != null ? rl.getNewStatus().name() : null)
                .feedbackComments(rl.getFeedbackComments())
                .createdAt(rl.getCreatedAt())
                .itemId(rl.getItem() != null ? rl.getItem().getId() : null)
                .itemTitle(rl.getItem() != null ? rl.getItem().getTitle() : null)
                .build());
    }

    @Transactional
    public void reviewItem(Long itemId, AdminItemStatusRequest req, UUID actorId, String ipAddress) {
        String action = req.getAction().toUpperCase();
        if (!Set.of("APPROVE", "APPROVE_ANNOUNCEMENT", "REQUEST_REVISION").contains(action)) {
            throw new BadRequestException(
                    "Unknown action: " + req.getAction() + ". Allowed: APPROVE, APPROVE_ANNOUNCEMENT, REQUEST_REVISION");
        }

        SectionItem item = sectionItemRepository.findById(itemId)
                .orElseThrow(() -> new ResourceNotFoundException("Item not found"));

        if (item.getStatus() != PublishStatus.IN_REVIEW) {
            throw new BadRequestException("Item is not IN_REVIEW (current status: " + item.getStatus() + ")");
        }

        Course course = item.getSection().getCourse();
        ContentReleaseTrack track = item.getContentReleaseTrack();

        switch (action) {
            case "APPROVE" -> {
                PublishStatus previousStatus = item.getStatus();
                if (track == ContentReleaseTrack.DIRECT || track == ContentReleaseTrack.ANNOUNCED) {
                    item.setStatus(PublishStatus.PUBLISHED);
                    if (track == ContentReleaseTrack.DIRECT && item.getAvailableAt() == null) {
                        item.setAvailableAt(OffsetDateTime.now());
                    }
                    publishSection(item);
                } else if (track == ContentReleaseTrack.PENDING_ANNOUNCEMENT) {
                    if (!isContentComplete(item)) {
                        throw new BadRequestException(
                                "Content is not attached. Use APPROVE_ANNOUNCEMENT to approve only the announcement.");
                    }
                    item.setContentReleaseTrack(ContentReleaseTrack.ANNOUNCED);
                    item.setStatus(PublishStatus.PUBLISHED);
                    publishSection(item);
                } else {
                    throw new BadRequestException(
                            "APPROVE is not valid for track: " + track);
                }
                sectionItemRepository.save(item);
                reviewLogRepository.save(ReviewLog.builder()
                        .course(course).item(item).reviewerId(actorId)
                        .previousStatus(previousStatus).newStatus(item.getStatus())
                        .feedbackComments(req.getReason()).build());
                auditLogService.log(actorId, "ITEM_APPROVED", "ITEM", itemId.toString(),
                        req.getReason() != null ? Map.of("reason", req.getReason()) : Map.of(), ipAddress);
            }
            case "APPROVE_ANNOUNCEMENT" -> {
                if (track != ContentReleaseTrack.PENDING_ANNOUNCEMENT) {
                    throw new BadRequestException(
                            "APPROVE_ANNOUNCEMENT is only valid for PENDING_ANNOUNCEMENT items (current track: " + track + ")");
                }
                item.setContentReleaseTrack(ContentReleaseTrack.ANNOUNCED);
                item.setStatus(PublishStatus.DRAFT);
                sectionItemRepository.save(item);
                reviewLogRepository.save(ReviewLog.builder()
                        .course(course).item(item).reviewerId(actorId)
                        .previousStatus(PublishStatus.IN_REVIEW).newStatus(PublishStatus.DRAFT)
                        .feedbackComments(req.getReason()).build());
                auditLogService.log(actorId, "ITEM_ANNOUNCEMENT_APPROVED", "ITEM", itemId.toString(),
                        Map.of(), ipAddress);
            }
            case "REQUEST_REVISION" -> {
                if (req.getReason() == null || req.getReason().isBlank()) {
                    throw new BadRequestException("Reason is required for REQUEST_REVISION");
                }
                if (track == ContentReleaseTrack.PENDING_ANNOUNCEMENT) {
                    item.setContentReleaseTrack(ContentReleaseTrack.SCHEDULED);
                } else if (track != ContentReleaseTrack.DIRECT && track != ContentReleaseTrack.ANNOUNCED) {
                    throw new BadRequestException(
                            "REQUEST_REVISION is not valid for track: " + track);
                }
                item.setStatus(PublishStatus.NEEDS_REVISION);
                sectionItemRepository.save(item);
                reviewLogRepository.save(ReviewLog.builder()
                        .course(course).item(item).reviewerId(actorId)
                        .previousStatus(PublishStatus.IN_REVIEW).newStatus(PublishStatus.NEEDS_REVISION)
                        .feedbackComments(req.getReason()).build());
                auditLogService.log(actorId, "ITEM_REVISION_REQUESTED", "ITEM", itemId.toString(),
                        Map.of("reason", req.getReason()), ipAddress);
            }
        }
    }

    @Transactional
    public void updateSchedule(Long itemId, AdminScheduleRequest req, UUID actorId) {
        SectionItem item = sectionItemRepository.findById(itemId)
                .orElseThrow(() -> new ResourceNotFoundException("Item not found"));

        if (item.getStatus() != PublishStatus.PUBLISHED) {
            throw new BadRequestException("Item must be PUBLISHED to update its schedule (current status: " + item.getStatus() + ")");
        }

        OffsetDateTime now = OffsetDateTime.now();
        OffsetDateTime availableAt = req.getAvailableAt() != null ? req.getAvailableAt() : now;

        if (req.getAvailableAt() != null && !req.getAvailableAt().isAfter(now)) {
            throw new BadRequestException("availableAt must be a future date");
        }

        item.setAvailableAt(availableAt);
        sectionItemRepository.save(item);

        String detail = availableAt.toString();
        auditLogService.log(actorId, "ITEM_SCHEDULE_UPDATED", "ITEM", itemId.toString(),
                Map.of("availableAt", detail), null);
    }

    // -------------------------------------------------------------------------
    // Private helpers
    // -------------------------------------------------------------------------

    private void publishSection(SectionItem item) {
        if (item.getSection().getStatus() != PublishStatus.PUBLISHED) {
            item.getSection().setStatus(PublishStatus.PUBLISHED);
        }
    }

    private boolean isContentComplete(SectionItem item) {
        return switch (item.getItemType()) {
            case VIDEO -> videoContentRepository.findByItemId(item.getId())
                    .map(vc -> vc.getMediaAssetId() != null)
                    .orElse(false);
            case RESOURCE -> resourceContentRepository.findByItemId(item.getId())
                    .map(rc -> rc.getFileUrl() != null)
                    .orElse(false);
            case QUIZ, CODING_TASK -> true;
        };
    }
}
