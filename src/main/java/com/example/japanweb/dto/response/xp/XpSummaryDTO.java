package com.example.japanweb.dto.response.xp;

import java.util.List;

public record XpSummaryDTO(
        long totalXp,
        int level,
        int xpInLevel,
        int xpPerLevel,
        long earnedToday,
        List<Task> tasks
) {
    public record Task(String code, String title, int progress, int target, int rewardXp, boolean done) {
    }
}
