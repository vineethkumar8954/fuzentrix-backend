package com.fuzentrix.backend.service.admin;

import com.fuzentrix.backend.dto.response.admin.AdminItemPreviewResponse;
import com.fuzentrix.backend.entity.Quiz;
import com.fuzentrix.backend.entity.QuizQuestion;
import com.fuzentrix.backend.entity.QuestionOption;
import com.fuzentrix.backend.entity.SectionItem;
import com.fuzentrix.backend.exception.ResourceNotFoundException;
import com.fuzentrix.backend.repository.CodingTaskRepository;
import com.fuzentrix.backend.repository.QuizQuestionRepository;
import com.fuzentrix.backend.repository.QuizRepository;
import com.fuzentrix.backend.repository.SectionItemRepository;
import com.fuzentrix.backend.service.StorageService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AdminItemPreviewService {

    private final SectionItemRepository sectionItemRepository;
    private final QuizRepository quizRepository;
    private final QuizQuestionRepository quizQuestionRepository;
    private final CodingTaskRepository codingTaskRepository;
    private final StorageService storageService;
    private final ContentPreviewHelper contentPreviewHelper;

    @Transactional(readOnly = true)
    public AdminItemPreviewResponse previewItem(UUID courseId, Long itemId) {
        SectionItem item = sectionItemRepository.findByIdAndSectionCourseIdAndIsDeletedFalse(itemId, courseId)
                .orElseThrow(() -> new ResourceNotFoundException("Item not found"));

        AdminItemPreviewResponse.AdminItemPreviewResponseBuilder builder = AdminItemPreviewResponse.builder()
                .itemId(item.getId())
                .title(item.getTitle())
                .itemType(item.getItemType().name())
                .status(item.getStatus().name())
                .sortOrder(item.getSortOrder())
                .contentReleaseTrack(item.getContentReleaseTrack().name())
                .availableAt(item.getAvailableAt())
                .previewEnabled(item.getPreviewEnabled());

        switch (item.getItemType()) {
            case VIDEO -> builder.video(buildVideoPreview(item));
            case RESOURCE -> builder.resource(buildResourcePreview(item));
            case QUIZ -> builder.quiz(buildQuizPreview(item));
            case CODING_TASK -> builder.codingTask(buildCodingTaskPreview(item));
        }

        return builder.build();
    }

    private AdminItemPreviewResponse.VideoPreview buildVideoPreview(SectionItem item) {
        ContentPreviewHelper.VideoPreviewResult preview = contentPreviewHelper.buildVideoPreview(item);
        return AdminItemPreviewResponse.VideoPreview.builder()
                .durationSeconds(preview.durationSeconds())
                .mediaAssetPublicId(preview.mediaAssetPublicId())
                .manifestUrl(preview.manifestUrl())
                .token(preview.token())
                .expiry(preview.expiry())
                .build();
    }

    private AdminItemPreviewResponse.ResourcePreview buildResourcePreview(SectionItem item) {
        ContentPreviewHelper.ResourcePreviewResult preview = contentPreviewHelper.buildResourcePreview(item);
        return AdminItemPreviewResponse.ResourcePreview.builder()
                .resourceType(preview.resourceType().name())
                .resourceUrl(preview.resourceUrl())
                .expiresAt(preview.expiresAt())
                .build();
    }

    private AdminItemPreviewResponse.QuizPreview buildQuizPreview(SectionItem item) {
        Quiz quiz = quizRepository.findByItemId(item.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Quiz not found"));

        List<QuizQuestion> questions = quizQuestionRepository.findByQuizIdWithOptions(quiz.getId());

        return AdminItemPreviewResponse.QuizPreview.builder()
                .passingScorePercentage(quiz.getPassingScorePercentage())
                .maxAttempts(quiz.getMaxAttempts())
                .timeLimitSeconds(quiz.getTimeLimitSeconds())
                .questions(questions.stream().map(this::toQuestionPreview).toList())
                .build();
    }

    private AdminItemPreviewResponse.QuizQuestionPreview toQuestionPreview(QuizQuestion question) {
        return AdminItemPreviewResponse.QuizQuestionPreview.builder()
                .id(question.getId())
                .questionText(question.getQuestionText())
                .questionType(question.getQuestionType().name())
                .points(question.getPoints())
                .sortOrder(question.getSortOrder())
                .attachedImageUrl(presignIfPresent(question.getAttachedImageS3Key()))
                .options(question.getOptions().stream().sorted(java.util.Comparator.comparing(QuestionOption::getId)).map(this::toOptionPreview).toList())
                .build();
    }

    private AdminItemPreviewResponse.QuizOptionPreview toOptionPreview(QuestionOption option) {
        return AdminItemPreviewResponse.QuizOptionPreview.builder()
                .id(option.getId())
                .optionText(option.getOptionText())
                .isCorrect(option.getIsCorrect())
                .explanation(option.getExplanation())
                .attachedImageUrl(presignIfPresent(option.getAttachedImageS3Key()))
                .build();
    }

    private AdminItemPreviewResponse.CodingTaskPreview buildCodingTaskPreview(SectionItem item) {
        return codingTaskRepository.findByItemId(item.getId())
                .map(task -> AdminItemPreviewResponse.CodingTaskPreview.builder()
                        .problemStatement(task.getProblemStatement())
                        .starterCode(task.getStarterCode())
                        .expectedOutput(task.getExpectedOutput())
                        .build())
                .orElseThrow(() -> new ResourceNotFoundException("Coding task not found"));
    }

    private String presignIfPresent(String s3Key) {
        if (s3Key == null || s3Key.isBlank()) {
            return null;
        }
        return storageService.getPresignedUrl(s3Key);
    }
}
