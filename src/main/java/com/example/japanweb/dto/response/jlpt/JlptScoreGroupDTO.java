package com.example.japanweb.dto.response.jlpt;

/** One scoring section of the JLPT with its minimum. */
public record JlptScoreGroupDTO(String code, int score, int maxScore, int minimum, boolean passed) {
}
