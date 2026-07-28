package com.fuzentrix.backend.service.student;

import com.fuzentrix.backend.dto.request.student.AnswerSubmission;
import com.fuzentrix.backend.dto.request.student.SubmitQuizRequest;
import com.fuzentrix.backend.dto.response.student.*;
import com.fuzentrix.backend.entity.*;
import com.fuzentrix.backend.enums.*;
import com.fuzentrix.backend.exception.*;
import com.fuzentrix.backend.repository.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class QuizAttemptService {

    private final StudentProgressRepository progressRepository;
    private final StudentQuizAttemptRepository attemptRepository;
    private final StudentAnswerRepository answerRepository;
    private final QuizRepository quizRepository;
    private final QuizQuestionRepository questionRepository;
    private final ProgressRecalculationService progressRecalcService;
    private final StudentItemService itemService;

    @Value("${cdn.base-url}")
    private String cdnBaseUrl;

    @Transactional(readOnly = true)
    public List<QuizAttemptListItemResponse> listAttempts(UUID courseId, Long itemId, UUID userId) {
        Enrollment enrollment = itemService.requireActiveEnrollment(userId, courseId);
        requireQuizItem(itemId, courseId);

        StudentProgress progress = progressRepository
                .findByEnrollmentIdAndItemId(enrollment.getId(), itemId)
                .orElse(null);

        if (progress == null) return List.of();

        List<StudentQuizAttempt> attempts = attemptRepository.findSubmittedByProgressId(progress.getId());

        List<QuizAttemptListItemResponse> result = new ArrayList<>();
        for (int i = 0; i < attempts.size(); i++) {
            StudentQuizAttempt a = attempts.get(i);
            result.add(QuizAttemptListItemResponse.builder()
                    .attemptId(a.getId())
                    .attemptNumber(i + 1)
                    .scorePercentage(a.getScorePercentage())
                    .isPassing(a.getIsPassing())
                    .submittedAt(a.getSubmittedAt())
                    .isRevealed(Boolean.TRUE.equals(a.getIsFinal()))
                    .build());
        }
        return result;
    }

    @Transactional
    public AttemptStartResult startOrResumeAttemptWithStatus(UUID courseId, Long itemId, UUID userId) {
        Enrollment enrollment = itemService.requireActiveEnrollment(userId, courseId);
        SectionItem item = requireQuizItem(itemId, courseId);
        requireItemUnlocked(enrollment, item, courseId);

        Quiz quiz = quizRepository.findByItemId(itemId)
                .orElseThrow(() -> new ResourceNotFoundException("Quiz not found"));

        StudentProgress progress = progressRepository
                .findByEnrollmentIdAndItemId(enrollment.getId(), itemId)
                .orElseGet(() -> {
                    StudentProgress p = StudentProgress.builder()
                            .enrollment(enrollment)
                            .item(item)
                            .status(ProgressStatus.IN_PROGRESS)
                            .startedAt(OffsetDateTime.now())
                            .build();
                    return progressRepository.save(p);
                });

        if (attemptRepository.existsByProgressIdAndIsFinalTrue(progress.getId())) {
            throw new ConflictException("Answers have already been revealed; no further attempts allowed");
        }

        Optional<StudentQuizAttempt> existingOpen = attemptRepository.findOpenAttemptByProgressId(progress.getId());
        if (existingOpen.isPresent()) {
            StudentQuizAttempt attempt = existingOpen.get();
            int attemptNumber = (int) attemptRepository.countSubmittedByProgressId(progress.getId()) + 1;
            return new AttemptStartResult(false, buildStartResponse(attempt, attemptNumber, quiz));
        }

        OffsetDateTime now = OffsetDateTime.now();
        Integer snapshot = quiz.getTimeLimitSeconds();
        OffsetDateTime expiresAt = (snapshot != null) ? now.plusSeconds(snapshot) : null;

        StudentQuizAttempt attempt = StudentQuizAttempt.builder()
                .progress(progress)
                .quiz(quiz)
                .startedAt(now)
                .isFinal(false)
                .timeLimitSecondsSnapshot(snapshot)
                .expiresAt(expiresAt)
                .build();
        attempt = attemptRepository.save(attempt);

        int attemptNumber = (int) attemptRepository.countSubmittedByProgressId(progress.getId()) + 1;
        return new AttemptStartResult(true, buildStartResponse(attempt, attemptNumber, quiz));
    }

    public record AttemptStartResult(boolean created, StartAttemptResponse response) {}

    @Transactional(readOnly = true)
    public AttemptStateResponse getAttemptState(Long attemptId, UUID userId) {
        StudentQuizAttempt attempt = requireAttemptOwner(attemptId, userId);

        if (attempt.getSubmittedAt() == null) {
            throw new BadRequestException("Attempt is still open; use POST to start/resume");
        }

        List<StudentAnswer> answers = answerRepository.findByAttemptIdWithQuestion(attemptId);
        boolean isRevealed = Boolean.TRUE.equals(attempt.getIsFinal());
        int attemptNumber = computeAttemptNumber(attempt);

        return AttemptStateResponse.builder()
                .attemptId(attempt.getId())
                .attemptNumber(attemptNumber)
                .isSubmitted(true)
                .isRevealed(isRevealed)
                .submissionMode(attempt.getSubmissionMode())
                .startedAt(attempt.getStartedAt())
                .submittedAt(attempt.getSubmittedAt())
                .scorePercentage(attempt.getScorePercentage())
                .isPassing(attempt.getIsPassing())
                .results(buildQuestionResults(answers, isRevealed))
                .build();
    }

    @Transactional
    public SubmitAttemptResponse submitAttempt(Long attemptId, UUID userId, SubmitQuizRequest req) {
        StudentQuizAttempt attempt = requireAttemptOwner(attemptId, userId);

        if (attempt.getSubmittedAt() != null) {
            throw new ConflictException("Attempt already submitted");
        }

        if (attempt.getExpiresAt() != null) {
            OffsetDateTime graceDeadline = attempt.getExpiresAt().plusSeconds(30);
            if (OffsetDateTime.now().isAfter(graceDeadline)) {
                throw new ConflictException("Attempt has expired");
            }
        }

        Quiz quiz = attempt.getQuiz();
        List<QuizQuestion> questions = questionRepository.findByQuizIdOrderBySortOrderAsc(quiz.getId());

        Map<Long, AnswerSubmission> answerMap = req.getAnswers().stream()
                .collect(Collectors.toMap(AnswerSubmission::getQuestionId, a -> a));

        int totalPoints = 0;
        int earnedPoints = 0;
        List<StudentAnswer> savedAnswers = new ArrayList<>();

        for (QuizQuestion question : questions) {
            int pts = question.getPoints() != null ? question.getPoints() : 1;
            totalPoints += pts;

            AnswerSubmission submission = answerMap.get(question.getId());
            List<Long> selectedOptionIds = submission != null ? submission.getSelectedOptionIds() : List.of();
            String shortAnswerText = submission != null ? submission.getShortAnswerText() : null;

            boolean isCorrect = evaluateAnswer(question, selectedOptionIds, shortAnswerText);
            int pointsAwarded = isCorrect ? pts : 0;
            earnedPoints += pointsAwarded;

            StudentAnswer answer = StudentAnswer.builder()
                    .attempt(attempt)
                    .question(question)
                    .selectedOptionIds(toArray(selectedOptionIds))
                    .shortAnswerText(shortAnswerText)
                    .isCorrect(isCorrect)
                    .pointsAwarded(pointsAwarded)
                    .build();
            savedAnswers.add(answer);
        }
        answerRepository.saveAll(savedAnswers);

        int scorePercentage = totalPoints > 0
                ? (int) Math.floor((double) earnedPoints / totalPoints * 100)
                : 0;
        boolean isPassing = scorePercentage >= quiz.getPassingScorePercentage();

        attempt.setScorePercentage(scorePercentage);
        attempt.setIsPassing(isPassing);
        attempt.setSubmittedAt(OffsetDateTime.now());
        attempt.setSubmissionMode(QuizSubmissionMode.MANUAL);
        attemptRepository.save(attempt);

        StudentProgress progress = attempt.getProgress();
        Enrollment enrollment = progress.getEnrollment();
        boolean wasAlreadyCompleted = progress.getStatus() == ProgressStatus.COMPLETED;

        if (isPassing && !wasAlreadyCompleted) {
            progress.setStatus(ProgressStatus.COMPLETED);
            progress.setCompletedAt(OffsetDateTime.now());
            progress.setCompletionSource("QUIZ_PASSED");
            progressRepository.save(progress);
        }

        enrollment.setLastAccessedAt(OffsetDateTime.now());
        ProgressResult result = progressRecalcService.onItemCompleted(
                enrollment, progress.getItem(), wasAlreadyCompleted || !isPassing);

        return SubmitAttemptResponse.builder()
                .attemptId(attempt.getId())
                .isRevealed(false)
                .submissionMode(QuizSubmissionMode.MANUAL)
                .scorePercentage(scorePercentage)
                .isPassing(isPassing)
                .courseCompletionPercentage(result.getCourseCompletionPercentage())
                .status(progress.getStatus().name())
                .newlyCompletedItem(result.isNewlyCompletedItem())
                .itemUnlocked(result.isItemUnlocked())
                .newlyUnlockedItemId(result.getNewlyUnlockedItemId())
                .results(buildSubmitResults(savedAnswers, questions))
                .build();
    }

    @Transactional
    public AttemptStateResponse revealAnswers(Long attemptId, UUID userId) {
        StudentQuizAttempt attempt = requireAttemptOwner(attemptId, userId);

        if (attempt.getSubmittedAt() == null) {
            throw new BadRequestException("Attempt must be submitted before revealing answers");
        }
        if (Boolean.TRUE.equals(attempt.getIsFinal())) {
            throw new ConflictException("Answers have already been revealed");
        }

        attempt.setIsFinal(true);
        attemptRepository.save(attempt);

        List<StudentAnswer> answers = answerRepository.findByAttemptIdWithQuestion(attemptId);
        int attemptNumber = computeAttemptNumber(attempt);

        return AttemptStateResponse.builder()
                .attemptId(attempt.getId())
                .attemptNumber(attemptNumber)
                .isSubmitted(true)
                .isRevealed(true)
                .submissionMode(attempt.getSubmissionMode())
                .startedAt(attempt.getStartedAt())
                .submittedAt(attempt.getSubmittedAt())
                .scorePercentage(attempt.getScorePercentage())
                .isPassing(attempt.getIsPassing())
                .results(buildQuestionResults(answers, true))
                .build();
    }

    @Scheduled(fixedDelay = 60_000)
    @SchedulerLock(name = "quiz_auto_timeout_sweep", lockAtMostFor = "55s", lockAtLeastFor = "10s")
    @Transactional
    public void sweepExpiredAttempts() {
        List<StudentQuizAttempt> expired = attemptRepository.findExpiredOpenAttempts(OffsetDateTime.now());
        if (expired.isEmpty()) return;

        log.info("Auto-timeout sweep: processing {} expired attempts", expired.size());
        for (StudentQuizAttempt attempt : expired) {
            try {
                attempt.setSubmittedAt(OffsetDateTime.now());
                attempt.setSubmissionMode(QuizSubmissionMode.AUTO_TIMEOUT);
                attempt.setScorePercentage(0);
                attempt.setIsPassing(false);
                attemptRepository.save(attempt);
            } catch (Exception e) {
                log.error("Failed to auto-timeout attempt id={}", attempt.getId(), e);
            }
        }
    }

    private SectionItem requireQuizItem(Long itemId, UUID courseId) {
        SectionItem item = itemService.requirePublishedItem(itemId, courseId);
        if (item.getItemType() != ItemType.QUIZ) {
            throw new BadRequestException("Item is not a quiz");
        }
        return item;
    }

    private void requireItemUnlocked(Enrollment enrollment, SectionItem item, UUID courseId) {
        if (!progressRecalcService.isItemUnlocked(enrollment, item, courseId)) {
            throw new UnauthorizedException("Item is locked");
        }
    }

    private StudentQuizAttempt requireAttemptOwner(Long attemptId, UUID userId) {
        StudentQuizAttempt attempt = attemptRepository.findById(attemptId)
                .orElseThrow(() -> new ResourceNotFoundException("Attempt not found"));

        UUID ownerUserId = attempt.getProgress().getEnrollment().getUser().getId();
        if (!ownerUserId.equals(userId)) {
            throw new UnauthorizedException("Not your attempt");
        }
        return attempt;
    }

    private int computeAttemptNumber(StudentQuizAttempt attempt) {
        List<StudentQuizAttempt> submitted = attemptRepository
                .findSubmittedByProgressId(attempt.getProgress().getId());
        for (int i = 0; i < submitted.size(); i++) {
            if (submitted.get(i).getId().equals(attempt.getId())) return i + 1;
        }
        return 1;
    }

    private StartAttemptResponse buildStartResponse(
            StudentQuizAttempt attempt, int attemptNumber, Quiz quiz) {

        List<QuizQuestion> questions = questionRepository.findByQuizIdOrderBySortOrderAsc(quiz.getId());
        List<QuestionForAttempt> questionDtos = questions.stream()
                .map(this::toQuestionForAttempt)
                .collect(Collectors.toList());

        return StartAttemptResponse.builder()
                .attemptId(attempt.getId())
                .attemptNumber(attemptNumber)
                .timeLimitSeconds(attempt.getTimeLimitSecondsSnapshot() != null
                        ? attempt.getTimeLimitSecondsSnapshot()
                        : quiz.getTimeLimitSeconds())
                .startedAt(attempt.getStartedAt())
                .expiresAt(attempt.getExpiresAt())
                .questions(questionDtos)
                .build();
    }

    private QuestionForAttempt toQuestionForAttempt(QuizQuestion question) {
        String imageUrl = question.getAttachedImageS3Key() != null
                ? cdnBaseUrl + "/" + question.getAttachedImageS3Key()
                : null;

        List<OptionForAttempt> options = question.getOptions().stream()
                .sorted(Comparator.comparing(QuestionOption::getId))
                .map(opt -> {
                    String optImageUrl = opt.getAttachedImageS3Key() != null
                            ? cdnBaseUrl + "/" + opt.getAttachedImageS3Key()
                            : null;
                    return OptionForAttempt.builder()
                            .optionId(opt.getId())
                            .optionText(opt.getOptionText())
                            .attachedImageUrl(optImageUrl)
                            .build();
                })
                .collect(Collectors.toList());

        return QuestionForAttempt.builder()
                .questionId(question.getId())
                .questionText(question.getQuestionText())
                .questionType(question.getQuestionType())
                .points(question.getPoints() != null ? question.getPoints() : 1)
                .attachedImageUrl(imageUrl)
                .options(options)
                .build();
    }

    private boolean evaluateAnswer(QuizQuestion question, List<Long> selectedOptionIds, String shortAnswerText) {
        return switch (question.getQuestionType()) {
            case SINGLE_SELECT, TRUE_FALSE -> {
                Set<Long> correctIds = question.getOptions().stream()
                        .filter(opt -> Boolean.TRUE.equals(opt.getIsCorrect()))
                        .map(QuestionOption::getId)
                        .collect(Collectors.toSet());
                yield selectedOptionIds != null
                        && selectedOptionIds.size() == 1
                        && correctIds.contains(selectedOptionIds.get(0));
            }
            case MULTI_SELECT -> {
                Set<Long> correctIds = question.getOptions().stream()
                        .filter(opt -> Boolean.TRUE.equals(opt.getIsCorrect()))
                        .map(QuestionOption::getId)
                        .collect(Collectors.toSet());
                Set<Long> selected = selectedOptionIds != null
                        ? new HashSet<>(selectedOptionIds) : Set.of();
                yield correctIds.equals(selected);
            }
            case SHORT_ANSWER -> false;
        };
    }

    private List<QuestionResult> buildQuestionResults(List<StudentAnswer> answers, boolean isRevealed) {
        return answers.stream().map(answer -> {
            QuizQuestion question = answer.getQuestion();
            List<Long> selectedIds = answer.getSelectedOptionIds() != null
                    ? Arrays.asList(answer.getSelectedOptionIds())
                    : List.of();

            QuestionResult.QuestionResultBuilder builder = QuestionResult.builder()
                    .questionId(question.getId())
                    .questionText(question.getQuestionText())
                    .selectedOptionIds(selectedIds)
                    .isCorrect(answer.getIsCorrect())
                    .pointsAwarded(answer.getPointsAwarded());

            if (isRevealed) {
                List<Long> correctIds = question.getOptions().stream()
                        .filter(opt -> Boolean.TRUE.equals(opt.getIsCorrect()))
                        .map(QuestionOption::getId)
                        .collect(Collectors.toList());
                String explanation = question.getOptions().stream()
                        .filter(opt -> Boolean.TRUE.equals(opt.getIsCorrect()))
                        .findFirst()
                        .map(QuestionOption::getExplanation)
                        .orElse(null);
                builder.correctOptionIds(correctIds).explanation(explanation);
            }

            return builder.build();
        }).collect(Collectors.toList());
    }

    private List<QuestionResult> buildSubmitResults(List<StudentAnswer> answers, List<QuizQuestion> questions) {
        return answers.stream().map(answer -> {
            List<Long> selectedIds = answer.getSelectedOptionIds() != null
                    ? Arrays.asList(answer.getSelectedOptionIds())
                    : List.of();

            return QuestionResult.builder()
                    .questionId(answer.getQuestion().getId())
                    .selectedOptionIds(selectedIds)
                    .isCorrect(answer.getIsCorrect())
                    .pointsAwarded(answer.getPointsAwarded())
                    .build();
        }).collect(Collectors.toList());
    }

    private Long[] toArray(List<Long> ids) {
        if (ids == null || ids.isEmpty()) return new Long[0];
        return ids.toArray(new Long[0]);
    }
}
