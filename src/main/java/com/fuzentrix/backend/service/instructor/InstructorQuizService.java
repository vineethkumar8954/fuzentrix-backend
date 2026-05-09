package com.fuzentrix.backend.service.instructor;

import com.fuzentrix.backend.dto.request.CreateQuestionRequest;
import com.fuzentrix.backend.dto.request.QuestionOptionRequest;
import com.fuzentrix.backend.dto.request.UpdateQuestionRequest;
import com.fuzentrix.backend.dto.response.QuestionOptionResponse;
import com.fuzentrix.backend.dto.response.QuizQuestionResponse;
import com.fuzentrix.backend.entity.*;
import com.fuzentrix.backend.enums.ItemType;
import com.fuzentrix.backend.enums.PublishStatus;
import com.fuzentrix.backend.enums.QuestionType;
import com.fuzentrix.backend.exception.BadRequestException;
import com.fuzentrix.backend.exception.ResourceNotFoundException;
import com.fuzentrix.backend.repository.QuestionOptionRepository;
import com.fuzentrix.backend.repository.QuizQuestionRepository;
import com.fuzentrix.backend.repository.QuizRepository;
import com.fuzentrix.backend.security.CourseAuthorizationHelper;
import com.fuzentrix.backend.security.ResourceOwnershipValidator;
import com.fuzentrix.backend.service.CourseContentGuard;
import com.fuzentrix.backend.util.S3KeyGenerator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
@RequiredArgsConstructor
public class InstructorQuizService {

    private final QuizRepository quizRepository;
    private final QuizQuestionRepository questionRepository;
    private final QuestionOptionRepository optionRepository;
    private final CourseAuthorizationHelper authHelper;
    private final ResourceOwnershipValidator resourceValidator;
    private final CourseContentGuard contentGuard;
    private final S3KeyGenerator s3KeyGenerator;

    @Transactional(readOnly = true)
    public List<QuizQuestionResponse> getQuestions(UUID courseId, Long itemId, UUID userId) {
        authHelper.loadAndAuthorize(courseId, userId);
        SectionItem item = resourceValidator.validateItem(itemId, courseId);
        if (item.getItemType() != ItemType.QUIZ) {
            throw new BadRequestException("Item is not a quiz");
        }
        Quiz quiz = quizRepository.findByItemId(itemId)
                .orElseThrow(() -> new ResourceNotFoundException("Quiz not found"));
        return questionRepository.findByQuizIdWithOptions(quiz.getId())
                .stream()
                .map(this::toQuizQuestionResponse)
                .toList();
    }

    @Transactional
    public QuizQuestionResponse addQuestion(UUID courseId, Long itemId, CreateQuestionRequest req, UUID userId) {
        GuardResult guard = applyGuards(courseId, itemId, userId);
        validateOptions(req.getQuestionType(), req.getOptions());

        if (req.getAttachedImageS3Key() != null) {
            s3KeyGenerator.validateS3Key(req.getAttachedImageS3Key(), courseId);
        }

        int sortOrder = questionRepository.findMaxSortOrderByQuizId(guard.quiz.getId()) + 1;

        QuizQuestion question = QuizQuestion.builder()
                .quiz(guard.quiz)
                .questionText(req.getQuestionText())
                .questionType(req.getQuestionType())
                .points(req.getPoints())
                .sortOrder(sortOrder)
                .attachedImageS3Key(req.getAttachedImageS3Key())
                .build();
        QuizQuestion savedQuestion = questionRepository.save(question);

        List<QuestionOption> savedOptions = saveOptions(savedQuestion, req.getOptions(), courseId);
        return toQuizQuestionResponse(savedQuestion, savedOptions);
    }

    @Transactional
    public QuizQuestionResponse updateQuestion(UUID courseId, Long itemId, Long questionId,
                                               UpdateQuestionRequest req, UUID userId) {
        applyGuards(courseId, itemId, userId);
        QuizQuestion question = resourceValidator.validateQuestion(questionId, itemId, courseId);
        validateOptions(req.getQuestionType(), req.getOptions());

        if (req.getAttachedImageS3Key() != null) {
            s3KeyGenerator.validateS3Key(req.getAttachedImageS3Key(), courseId);
        }

        question.setQuestionText(req.getQuestionText());
        question.setQuestionType(req.getQuestionType());
        question.setPoints(req.getPoints());
        question.setAttachedImageS3Key(req.getAttachedImageS3Key());
        questionRepository.save(question);

        optionRepository.deleteByQuestionId(questionId);
        saveOptions(question, req.getOptions(), courseId);

        return toQuizQuestionResponse(questionRepository.findById(questionId)
                .orElseThrow(() -> new ResourceNotFoundException("Question not found")));
    }

    @Transactional
    public void deleteQuestion(UUID courseId, Long itemId, Long questionId, UUID userId) {
        applyGuards(courseId, itemId, userId);
        QuizQuestion question = resourceValidator.validateQuestion(questionId, itemId, courseId);
        questionRepository.delete(question);
    }

    @Transactional
    public List<QuizQuestionResponse> reorderQuestions(UUID courseId, Long itemId,
                                                        List<Long> questionIds, UUID userId) {
        Course course = authHelper.loadAndAuthorize(courseId, userId);
        SectionItem item = resourceValidator.validateItem(itemId, courseId);
        if (item.getItemType() != ItemType.QUIZ) {
            throw new BadRequestException("Item is not a quiz");
        }
        Quiz quiz = quizRepository.findByItemId(itemId)
                .orElseThrow(() -> new ResourceNotFoundException("Quiz not found"));
        contentGuard.assertMutationAllowed(course);

        if (course.getStatus() == PublishStatus.PUBLISHED) {
            throw new IllegalStateException("Cannot reorder questions on a published course");
        }

        if (questionIds.size() != new HashSet<>(questionIds).size()) {
            throw new BadRequestException("Duplicate question IDs in reorder request");
        }

        List<QuizQuestion> existing = questionRepository.findByQuizIdWithOptions(quiz.getId());
        Set<Long> existingIds = new HashSet<>();
        existing.forEach(q -> existingIds.add(q.getId()));

        if (!new HashSet<>(questionIds).equals(existingIds)) {
            throw new BadRequestException("Must include all and only questions belonging to this quiz");
        }

        Map<Long, QuizQuestion> questionMap = new HashMap<>();
        existing.forEach(q -> questionMap.put(q.getId(), q));

        List<QuizQuestion> reordered = new ArrayList<>();
        for (int i = 0; i < questionIds.size(); i++) {
            QuizQuestion q = questionMap.get(questionIds.get(i));
            q.setSortOrder(i + 1);
            reordered.add(q);
        }

        return questionRepository.saveAll(reordered).stream()
                .map(this::toQuizQuestionResponse).toList();
    }

    // ── Private helpers ──────────────────────────────────────────────────────────

    private GuardResult applyGuards(UUID courseId, Long itemId, UUID userId) {
        Course course = authHelper.loadAndAuthorize(courseId, userId);
        SectionItem item = resourceValidator.validateItem(itemId, courseId);
        if (item.getItemType() != ItemType.QUIZ) {
            throw new BadRequestException("Item is not a quiz");
        }
        Quiz quiz = quizRepository.findByItemId(itemId)
                .orElseThrow(() -> new ResourceNotFoundException("Quiz not found"));
        contentGuard.assertMutationAllowed(course);
        contentGuard.assertSectionMutable(course, item.getSection());
        return new GuardResult(course, item, quiz);
    }

    private List<QuestionOption> saveOptions(QuizQuestion question, List<QuestionOptionRequest> options, UUID courseId) {
        if (options == null) return List.of();
        List<QuestionOption> saved = new ArrayList<>();
        for (QuestionOptionRequest opt : options) {
            if (opt.getAttachedImageS3Key() != null) {
                s3KeyGenerator.validateS3Key(opt.getAttachedImageS3Key(), courseId);
            }
            saved.add(optionRepository.save(QuestionOption.builder()
                    .question(question)
                    .optionText(opt.getOptionText())
                    .isCorrect(opt.getIsCorrect())
                    .explanation(opt.getExplanation())
                    .attachedImageS3Key(opt.getAttachedImageS3Key())
                    .build()));
        }
        return saved;
    }

    private void validateOptions(QuestionType type, List<QuestionOptionRequest> options) {
        if (type == QuestionType.SHORT_ANSWER) {
            throw new BadRequestException("SHORT_ANSWER questions are not supported");
        }
        if (options == null || options.size() < 2) {
            throw new BadRequestException("At least 2 options are required for " + type);
        }
        long correctCount = options.stream().filter(QuestionOptionRequest::getIsCorrect).count();
        switch (type) {
            case SINGLE_SELECT -> {
                if (correctCount != 1) {
                    throw new BadRequestException("SINGLE_SELECT must have exactly 1 correct option");
                }
            }
            case MULTI_SELECT -> {
                if (correctCount < 1) {
                    throw new BadRequestException("MULTI_SELECT must have at least 1 correct option");
                }
            }
            case TRUE_FALSE -> {
                if (options.size() != 2) {
                    throw new BadRequestException("TRUE_FALSE must have exactly 2 options");
                }
                if (correctCount != 1) {
                    throw new BadRequestException("TRUE_FALSE must have exactly 1 correct option");
                }
            }
            default -> { /* SHORT_ANSWER handled above */ }
        }
    }

    private QuizQuestionResponse toQuizQuestionResponse(QuizQuestion question, List<QuestionOption> options) {
        List<QuestionOptionResponse> optionResponses = options.stream()
                .map(o -> QuestionOptionResponse.builder()
                        .id(o.getId())
                        .optionText(o.getOptionText())
                        .isCorrect(o.getIsCorrect())
                        .explanation(o.getExplanation())
                        .attachedImageS3Key(o.getAttachedImageS3Key())
                        .build())
                .toList();
        return QuizQuestionResponse.builder()
                .id(question.getId())
                .questionText(question.getQuestionText())
                .questionType(question.getQuestionType().name())
                .points(question.getPoints())
                .sortOrder(question.getSortOrder())
                .attachedImageS3Key(question.getAttachedImageS3Key())
                .options(optionResponses)
                .build();
    }

    private QuizQuestionResponse toQuizQuestionResponse(QuizQuestion question) {
        List<QuestionOptionResponse> optionResponses = question.getOptions().stream()
                .map(o -> QuestionOptionResponse.builder()
                        .id(o.getId())
                        .optionText(o.getOptionText())
                        .isCorrect(o.getIsCorrect())
                        .explanation(o.getExplanation())
                        .attachedImageS3Key(o.getAttachedImageS3Key())
                        .build())
                .toList();
        return QuizQuestionResponse.builder()
                .id(question.getId())
                .questionText(question.getQuestionText())
                .questionType(question.getQuestionType().name())
                .points(question.getPoints())
                .sortOrder(question.getSortOrder())
                .attachedImageS3Key(question.getAttachedImageS3Key())
                .options(optionResponses)
                .build();
    }

    private record GuardResult(Course course, SectionItem item, Quiz quiz) {}
}
