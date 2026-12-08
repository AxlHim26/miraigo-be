package com.example.japanweb.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;
import java.time.LocalDateTime;

@Data
@Entity
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Table(name = "jlpt_exams")
public class JlptExam {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 40)
    private String code;

    @Column(nullable = false, length = 255)
    private String title;

    @Column(nullable = false, length = 10)
    private String level;

    @Column(name = "exam_year", nullable = false)
    private Integer examYear;

    @Column(name = "exam_month", nullable = false)
    private Integer examMonth;

    @Column(name = "total_duration_minutes", nullable = false)
    private Integer totalDurationMinutes;

    @Column(name = "is_published", nullable = false)
    private boolean published;

    @Enumerated(EnumType.STRING)
    @Column(name = "content_status", nullable = false, length = 20)
    @Builder.Default
    private JlptContentStatus contentStatus = JlptContentStatus.DRAFT;

    /** Null on exams that no lecturer has looked at, including rows that existed before reviews. */
    @Enumerated(EnumType.STRING)
    @Column(name = "review_status", length = 20)
    private JlptReviewStatus reviewStatus;

    @Column(name = "review_comment", length = 2000)
    private String reviewComment;

    /** User name rather than a foreign key, so removing an account keeps the history. */
    @Column(name = "reviewed_by", length = 50)
    private String reviewedBy;

    @Column(name = "reviewed_at")
    private LocalDateTime reviewedAt;

    public JlptReviewStatus getReviewStatus() {
        return reviewStatus == null ? JlptReviewStatus.PENDING : reviewStatus;
    }

    /** Changed content has to be checked again. */
    public void resetReview() {
        reviewStatus = JlptReviewStatus.PENDING;
        reviewComment = null;
        reviewedBy = null;
        reviewedAt = null;
    }

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
}
