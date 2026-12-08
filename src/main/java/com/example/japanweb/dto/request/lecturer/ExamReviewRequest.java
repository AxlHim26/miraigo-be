package com.example.japanweb.dto.request.lecturer;

import com.example.japanweb.entity.JlptReviewStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record ExamReviewRequest(
        @NotNull JlptReviewStatus decision,
        @Size(max = 2000) String comment
) {
}
