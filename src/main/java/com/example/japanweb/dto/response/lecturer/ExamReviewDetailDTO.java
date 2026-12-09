package com.example.japanweb.dto.response.lecturer;

import java.util.List;

/** An exam as a reviewer sees it: with the correct answers and explanations. */
public record ExamReviewDetailDTO(ExamReviewItemDTO exam, List<Section> sections) {

    public record Section(Long id, String title, List<Question> questions) {
    }

    public record Question(
            Long id,
            Integer number,
            String prompt,
            String passageText,
            String audioUrl,
            List<Option> options,
            String correctOptionKey,
            String explanation
    ) {
    }

    public record Option(String key, String text) {
    }
}
