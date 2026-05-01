package com.fuzentrix.backend.entity;

import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "student_answers")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class StudentAnswer {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "attempt_id", nullable = false)
    private StudentQuizAttempt attempt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "question_id", nullable = false)
    private QuizQuestion question;

    // PostgreSQL bigint[] — mapped directly via PostgreSQL JDBC driver.
    // If issues arise, use @Convert with AttributeConverter<Long[], String>.
    @Column(name = "selected_option_ids", columnDefinition = "bigint[]")
    private Long[] selectedOptionIds;

    @Column(name = "short_answer_text", columnDefinition = "TEXT")
    private String shortAnswerText;

    @Column(name = "is_correct", nullable = false)
    private Boolean isCorrect;

    @Column(name = "points_awarded", nullable = false)
    @Builder.Default
    private Integer pointsAwarded = 0;
}
