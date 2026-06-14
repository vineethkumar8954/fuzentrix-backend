package com.fuzentrix.backend.service.admin;

import com.fuzentrix.backend.dto.request.admin.AdminCompleteItemRequest;
import com.fuzentrix.backend.dto.request.admin.AdminProgressResetRequest;
import com.fuzentrix.backend.dto.response.admin.AdminProgressDetailResponse;
import com.fuzentrix.backend.dto.response.admin.AdminProgressItemResponse;
import com.fuzentrix.backend.entity.Enrollment;
import com.fuzentrix.backend.entity.SectionItem;
import com.fuzentrix.backend.entity.StudentProgress;
import com.fuzentrix.backend.enums.ContentReleaseTrack;
import com.fuzentrix.backend.enums.EnrollmentStatus;
import com.fuzentrix.backend.enums.ProgressStatus;
import com.fuzentrix.backend.exception.BadRequestException;
import com.fuzentrix.backend.exception.ResourceNotFoundException;
import com.fuzentrix.backend.repository.EnrollmentRepository;
import com.fuzentrix.backend.repository.SectionItemRepository;
import com.fuzentrix.backend.repository.StudentProgressRepository;
import com.fuzentrix.backend.repository.StudentQuizAttemptRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class AdminProgressService {

    private static final List<ContentReleaseTrack> ANNOUNCED_TRACKS =
            List.of(ContentReleaseTrack.ANNOUNCED);

    private final EnrollmentRepository enrollmentRepository;
    private final StudentProgressRepository progressRepository;
    private final StudentQuizAttemptRepository quizAttemptRepository;
    private final SectionItemRepository sectionItemRepository;
    private final AdminAuditLogService auditLogService;

    @Transactional(readOnly = true)
    public AdminProgressDetailResponse getEnrollmentProgress(UUID enrollmentId) {
        Enrollment enrollment = enrollmentRepository.findByIdWithJoins(enrollmentId)
                .orElseThrow(() -> new ResourceNotFoundException("Enrollment not found"));

        UUID courseId = enrollment.getCourse().getId();
        List<SectionItem> allItems = sectionItemRepository
                .findPublishedItemsForCourse(courseId, com.fuzentrix.backend.enums.PublishStatus.PUBLISHED);
        int totalCompletable = (int) allItems.stream()
                .filter(si -> si.getItemType() != com.fuzentrix.backend.enums.ItemType.CODING_TASK)
                .count();

        Map<Long, StudentProgress> progressMap = progressRepository.findAllByEnrollmentId(enrollmentId)
                .stream()
                .collect(Collectors.toMap(sp -> sp.getItem().getId(), sp -> sp));

        List<AdminProgressItemResponse> items = allItems.stream()
                .map(si -> {
                    StudentProgress sp = progressMap.get(si.getId());
                    return AdminProgressItemResponse.builder()
                            .itemId(si.getId())
                            .itemTitle(si.getTitle())
                            .itemType(si.getItemType().name())
                            .progressStatus(sp != null ? sp.getStatus().name() : ProgressStatus.NOT_STARTED.name())
                            .completionSource(sp != null ? sp.getCompletionSource() : null)
                            .watchedSecondsTotal(sp != null ? sp.getWatchedSecondsTotal() : null)
                            .startedAt(sp != null ? sp.getStartedAt() : null)
                            .completedAt(sp != null ? sp.getCompletedAt() : null)
                            .build();
                })
                .collect(Collectors.toList());

        return AdminProgressDetailResponse.builder()
                .enrollmentId(enrollmentId)
                .enrollmentStatus(enrollment.getStatus().name())
                .completionPercentage(enrollment.getCompletionPercentage())
                .completedItemsCount(enrollment.getCompletedItemsCount())
                .totalCompletableItems(totalCompletable)
                .completedAt(enrollment.getCompletedAt())
                .items(items)
                .build();
    }

    @Transactional
    public void resetProgress(
            UUID enrollmentId, AdminProgressResetRequest req, UUID actorId, String ipAddress) {

        if (!Boolean.TRUE.equals(req.getConfirm())) {
            throw new BadRequestException("confirm must be true to reset progress");
        }

        Enrollment enrollment = enrollmentRepository.findById(enrollmentId)
                .orElseThrow(() -> new ResourceNotFoundException("Enrollment not found"));

        quizAttemptRepository.deleteAllByEnrollmentId(enrollmentId);
        progressRepository.deleteAllByEnrollmentId(enrollmentId);

        enrollment.setCompletedItemsCount(0);
        enrollment.setCompletionPercentage(0);
        enrollment.setCompletedAt(null);
        enrollment.setProgressRecalculatedAt(OffsetDateTime.now());
        if (enrollment.getStatus() == EnrollmentStatus.COMPLETED) {
            enrollment.setStatus(EnrollmentStatus.ACTIVE);
        }
        enrollmentRepository.save(enrollment);

        Map<String, Object> meta = new java.util.HashMap<>();
        if (req.getReason() != null) meta.put("reason", req.getReason());
        auditLogService.log(actorId, "PROGRESS_RESET_ALL", "PROGRESS", enrollmentId.toString(), meta, ipAddress);
    }

    @Transactional
    public void overrideItemCompletion(
            UUID enrollmentId, Long itemId, AdminCompleteItemRequest req, UUID actorId, String ipAddress) {

        Enrollment enrollment = enrollmentRepository.findById(enrollmentId)
                .orElseThrow(() -> new ResourceNotFoundException("Enrollment not found"));

        SectionItem item = sectionItemRepository.findById(itemId)
                .orElseThrow(() -> new ResourceNotFoundException("Course item not found"));

        StudentProgress progress = progressRepository
                .findByEnrollmentIdAndItemId(enrollmentId, itemId)
                .orElse(null);

        OffsetDateTime now = OffsetDateTime.now();
        if (progress == null) {
            progress = StudentProgress.builder()
                    .enrollment(enrollment)
                    .item(item)
                    .status(ProgressStatus.COMPLETED)
                    .startedAt(now)
                    .completedAt(now)
                    .completionSource("ADMIN_OVERRIDE")
                    .build();
        } else {
            progress.setStatus(ProgressStatus.COMPLETED);
            progress.setCompletedAt(now);
            progress.setCompletionSource("ADMIN_OVERRIDE");
        }
        progressRepository.save(progress);
        recalculateEnrollmentSummary(enrollment);

        auditLogService.log(actorId, "PROGRESS_ITEM_COMPLETED", "PROGRESS", enrollmentId.toString(),
                Map.of("enrollmentId", enrollmentId.toString(),
                        "itemId", itemId.toString(),
                        "reason", req.getReason()),
                ipAddress);
    }

    public void recalculateEnrollmentSummary(Enrollment enrollment) {
        long completedCount = progressRepository.countCompletedByEnrollmentId(
                enrollment.getId(), ProgressStatus.COMPLETED);
        long total = sectionItemRepository
                .countTotalCompletableItems(enrollment.getCourse().getId(),
                        com.fuzentrix.backend.enums.PublishStatus.PUBLISHED,
                        com.fuzentrix.backend.enums.ItemType.CODING_TASK,
                        ANNOUNCED_TRACKS);

        int pct = total > 0 ? (int) Math.round(completedCount * 100.0 / total) : 0;

        enrollment.setCompletedItemsCount((int) completedCount);
        enrollment.setCompletionPercentage(pct);
        enrollment.setProgressRecalculatedAt(OffsetDateTime.now());

        if (pct == 100 && enrollment.getCompletedAt() == null) {
            enrollment.setCompletedAt(OffsetDateTime.now());
            enrollment.setStatus(EnrollmentStatus.COMPLETED);
        }
        if (pct < 100 && enrollment.getStatus() == EnrollmentStatus.COMPLETED) {
            enrollment.setCompletedAt(null);
            enrollment.setStatus(EnrollmentStatus.ACTIVE);
        }

        enrollmentRepository.save(enrollment);
    }
}
