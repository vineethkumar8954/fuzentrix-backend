package com.fuzentrix.backend.service.instructor;

import com.fuzentrix.backend.dto.response.*;
import com.fuzentrix.backend.entity.*;
import com.fuzentrix.backend.enums.ItemType;
import com.fuzentrix.backend.enums.PublishStatus;
import com.fuzentrix.backend.enums.UploadStatus;
import com.fuzentrix.backend.repository.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class InstructorDashboardService {

    private final CourseRepository courseRepository;
    private final SectionItemRepository sectionItemRepository;
    private final MediaAssetRepository mediaAssetRepository;
    private final QuizQuestionRepository quizQuestionRepository;
    private final ReviewLogRepository reviewLogRepository;

    @Transactional(readOnly = true)
    public InstructorDashboardSummaryResponse getSummary(UUID authorId) {
        // 1. All non-deleted courses owned by this instructor
        List<Course> courses = courseRepository
                .findByAuthorIdAndIsDeletedFalse(authorId, PageRequest.of(0, 1000))
                .getContent();

        if (courses.isEmpty()) {
            return InstructorDashboardSummaryResponse.builder()
                    .attentionItems(List.of())
                    .reviewPendingCourses(List.of())
                    .courseItemStats(List.of())
                    .build();
        }

        Set<UUID> courseIdSet = courses.stream().map(Course::getId).collect(Collectors.toSet());
        Map<UUID, Course> courseById = courses.stream().collect(Collectors.toMap(Course::getId, c -> c));

        // 2. All items across all instructor courses — single query
        List<SectionItem> allItems = sectionItemRepository.findAllByAuthorIdAndNotDeleted(authorId);

        // 3. Failed media across all courses — single query
        List<MediaAsset> failedMedia = mediaAssetRepository
                .findByCourseIdInAndUploadStatusAndIsDeletedFalse(courseIdSet, UploadStatus.FAILED);

        // 4. Items needing special handling
        List<Long> needsRevisionItemIds = allItems.stream()
                .filter(si -> si.getStatus() == PublishStatus.NEEDS_REVISION)
                .map(SectionItem::getId)
                .collect(Collectors.toList());

        List<Long> draftOrRevisionQuizItemIds = allItems.stream()
                .filter(si -> si.getItemType() == ItemType.QUIZ
                        && (si.getStatus() == PublishStatus.DRAFT || si.getStatus() == PublishStatus.NEEDS_REVISION))
                .map(SectionItem::getId)
                .collect(Collectors.toList());

        // 5. Batch-fetch latest NEEDS_REVISION review logs
        Map<Long, String> revisionNoteByItemId = new HashMap<>();
        if (!needsRevisionItemIds.isEmpty()) {
            List<ReviewLog> logs = reviewLogRepository.findNeedsRevisionLogsByItemIds(needsRevisionItemIds);
            // Sorted DESC by createdAt per item_id — keep first occurrence (latest) per item
            for (ReviewLog log : logs) {
                revisionNoteByItemId.putIfAbsent(log.getItem().getId(), log.getFeedbackComments());
            }
        }

        // 6. Batch-fetch quiz item IDs that already have questions
        Set<Long> quizItemIdsWithQuestions = new HashSet<>();
        if (!draftOrRevisionQuizItemIds.isEmpty()) {
            quizItemIdsWithQuestions.addAll(
                    quizQuestionRepository.findItemIdsWithQuestions(draftOrRevisionQuizItemIds));
        }

        // 7. Assemble attention items (one card per item) and per-course stats
        // LinkedHashMap preserves item order; key = item ID ensures at most one card per item.
        Map<Long, AttentionItemDto> itemAttentionMap = new LinkedHashMap<>();
        Map<UUID, Integer> inReviewCountByCourse = new HashMap<>();
        Map<UUID, CourseItemStatsDto> statsByCourse = new LinkedHashMap<>();

        // Initialize stats for every course
        for (Course course : courses) {
            statsByCourse.put(course.getId(), CourseItemStatsDto.builder()
                    .courseId(course.getId().toString())
                    .build());
        }

        for (SectionItem item : allItems) {
            UUID courseId = item.getSection().getCourse().getId();
            CourseItemStatsDto stats = statsByCourse.get(courseId);
            if (stats == null) continue;

            boolean isEmptyQuiz = item.getItemType() == ItemType.QUIZ
                    && !quizItemIdsWithQuestions.contains(item.getId());

            switch (item.getStatus()) {
                case PUBLISHED -> stats.setPublishedCount(stats.getPublishedCount() + 1);
                case IN_REVIEW -> {
                    stats.setInReviewCount(stats.getInReviewCount() + 1);
                    inReviewCountByCourse.merge(courseId, 1, Integer::sum);
                }
                case NEEDS_REVISION -> {
                    stats.setNeedsRevisionCount(stats.getNeedsRevisionCount() + 1);
                    String note = revisionNoteByItemId.getOrDefault(item.getId(), "Changes requested");
                    Course course = courseById.get(courseId);
                    String desc = (course != null ? course.getTitle() : "") + " · \"" + note + "\"";
                    if (isEmptyQuiz) {
                        desc += " · also has no questions";
                    }
                    itemAttentionMap.put(item.getId(), AttentionItemDto.builder()
                            .type("needs_revision")
                            .id(item.getId().toString())
                            .title(item.getTitle() + " — needs revision")
                            .desc(desc)
                            .actionText("Open item")
                            .courseId(courseId.toString())
                            .build());
                }
                case DRAFT -> {
                    stats.setDraftCount(stats.getDraftCount() + 1);
                    // Empty quiz card — only for DRAFT; NEEDS_REVISION quizzes are merged above
                    if (isEmptyQuiz) {
                        Course course = courseById.get(courseId);
                        itemAttentionMap.put(item.getId(), AttentionItemDto.builder()
                                .type("quiz_empty")
                                .id(item.getId().toString())
                                .title(item.getTitle() + " has no questions yet")
                                .desc((course != null ? course.getTitle() : "")
                                        + " · draft quiz can't be published without questions")
                                .actionText("Add questions")
                                .courseId(courseId.toString())
                                .build());
                    }
                }
                default -> {}
            }
        }

        List<AttentionItemDto> attentionItems = new ArrayList<>(itemAttentionMap.values());

        // Failed media attention items
        for (MediaAsset asset : failedMedia) {
            attentionItems.add(AttentionItemDto.builder()
                    .type("media_failed")
                    .id(asset.getPublicId().toString())
                    .title(asset.getOriginalFilename() + " — transcode failed")
                    .desc("Media Library · retry processing to make it linkable")
                    .actionText("Retry")
                    .courseId(asset.getCourseId().toString())
                    .build());
        }

        // Review pending courses
        List<ReviewPendingCourseDto> reviewPendingCourses = inReviewCountByCourse.entrySet().stream()
                .filter(e -> e.getValue() > 0)
                .map(e -> {
                    Course course = courseById.get(e.getKey());
                    return ReviewPendingCourseDto.builder()
                            .courseId(e.getKey().toString())
                            .courseTitle(course != null ? course.getTitle() : "")
                            .pendingCount(e.getValue())
                            .build();
                })
                .collect(Collectors.toList());

        return InstructorDashboardSummaryResponse.builder()
                .attentionItems(attentionItems)
                .reviewPendingCourses(reviewPendingCourses)
                .courseItemStats(new ArrayList<>(statsByCourse.values()))
                .build();
    }
}
