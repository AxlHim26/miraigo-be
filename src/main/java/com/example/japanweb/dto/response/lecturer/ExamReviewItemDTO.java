package com.example.japanweb.dto.response.lecturer;

import com.example.japanweb.entity.JlptReviewStatus;

import java.time.LocalDateTime;

public record ExamReviewItemDTO(
        Long id,
        String code,
        String title,
        String level,
        long questionCount,
        JlptReviewStatus reviewStatus,
        String reviewComment,
        String reviewedBy,
        LocalDateTime reviewedAt
) {
}
