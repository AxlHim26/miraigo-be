package com.example.japanweb.dto.response.xp;

import java.time.LocalDate;
import java.util.List;

/** The week's ranking by experience earned. Only user names are shown, never e-mail addresses. */
public record LeaderboardDTO(LocalDate weekStart, LocalDate weekEnd, List<Entry> entries, Me me) {

    public record Entry(int rank, String username, long xp, boolean you) {
    }

    /** The caller's own place; rank is null until they have earned XP this week. */
    public record Me(Integer rank, long xp) {
    }
}
