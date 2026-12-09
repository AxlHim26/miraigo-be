package com.example.japanweb.service;

import com.example.japanweb.dto.response.xp.LeaderboardDTO;
import com.example.japanweb.dto.response.xp.XpSummaryDTO;
import com.example.japanweb.entity.XpEvent;
import com.example.japanweb.repository.XpEventRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

/**
 * Experience points and the daily tasks that reward them.
 * Progress on a task is counted from the awards of the day, so nothing is stored twice.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class XpService {

    public static final int XP_PER_LEVEL = 200;
    static final int XP_PER_REVIEW = 2;
    static final int MAX_REVIEWS_PAID_PER_DAY = 25;
    static final int XP_PER_NEW_WORD = 3;
    static final int XP_PER_JLPT_ATTEMPT = 15;

    private static final String VOCAB_REVIEW = "VOCAB_REVIEW";
    private static final String VOCAB_NEW = "VOCAB_NEW";
    private static final String JLPT_SUBMIT = "JLPT_SUBMIT";
    private static final String TASK_BONUS = "TASK_BONUS";

    private record TaskDef(String code, String title, String source, int target, int reward) {
    }

    private static final List<TaskDef> TASKS = List.of(
            new TaskDef("REVIEW_WORDS", "Ôn 10 từ vựng", VOCAB_REVIEW, 10, 20),
            new TaskDef("LEARN_WORDS", "Học 5 từ mới", VOCAB_NEW, 5, 20),
            new TaskDef("JLPT_ATTEMPT", "Nộp 1 bài thi JLPT", JLPT_SUBMIT, 1, 30));

    private final XpEventRepository events;

    @Value("${app.timezone:Asia/Ho_Chi_Minh}")
    private String timezone;

    LocalDate today() {
        return LocalDate.now(ZoneId.of(timezone));
    }

    /** Called after a vocabulary review. A word counts as new the first time it is ever reviewed. */
    @Transactional
    public void recordVocabReview(Long userId, Long vocabId, boolean firstTime) {
        try {
            if (events.countByUserIdAndSourceAndAwardedOn(userId, VOCAB_REVIEW, today()) < MAX_REVIEWS_PAID_PER_DAY) {
                award(userId, VOCAB_REVIEW, "vr:" + UUID.randomUUID(), XP_PER_REVIEW);
            }
            if (firstTime) {
                award(userId, VOCAB_NEW, "vn:" + vocabId, XP_PER_NEW_WORD);
            }
            completeTasks(userId);
        } catch (RuntimeException exception) {
            log.warn("Could not record XP for a vocabulary review", exception);
        }
    }

    /** Called when an exam attempt is submitted; each attempt pays once. */
    @Transactional
    public void recordJlptSubmit(Long userId, Long attemptId) {
        try {
            award(userId, JLPT_SUBMIT, "jlpt:" + attemptId, XP_PER_JLPT_ATTEMPT);
            completeTasks(userId);
        } catch (RuntimeException exception) {
            log.warn("Could not record XP for a JLPT attempt", exception);
        }
    }

    @Transactional(readOnly = true)
    public XpSummaryDTO summary(Long userId) {
        LocalDate day = today();
        long total = events.totalXp(userId);
        List<XpSummaryDTO.Task> tasks = TASKS.stream().map(task -> {
            int count = (int) events.countByUserIdAndSourceAndAwardedOn(userId, task.source(), day);
            return new XpSummaryDTO.Task(task.code(), task.title(), Math.min(count, task.target()), task.target(),
                    task.reward(), count >= task.target());
        }).toList();
        return new XpSummaryDTO(total, (int) (total / XP_PER_LEVEL) + 1, (int) (total % XP_PER_LEVEL), XP_PER_LEVEL,
                events.xpOn(userId, day), tasks);
    }

    static final int LEADERBOARD_SIZE = 10;

    /** The ranking of the current week (Monday to Sunday), with the caller's place even outside the top. */
    @Transactional(readOnly = true)
    public LeaderboardDTO leaderboard(Long userId, String username) {
        LocalDate monday = today().with(java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY));
        LocalDate sunday = monday.plusDays(6);

        var top = events.topBetween(monday, sunday, LEADERBOARD_SIZE);
        List<LeaderboardDTO.Entry> entries = new java.util.ArrayList<>();
        int rank = 0;
        long previous = Long.MAX_VALUE;
        for (int index = 0; index < top.size(); index++) {
            long xp = top.get(index).getXp();
            if (xp < previous) {
                rank = index + 1; // learners with the same XP share a place
                previous = xp;
            }
            String name = top.get(index).getUsername();
            entries.add(new LeaderboardDTO.Entry(rank, name, xp, name.equals(username)));
        }

        long mine = events.xpBetween(userId, monday, sunday);
        Integer myRank = mine > 0 ? (int) events.countAbove(monday, sunday, mine) + 1 : null;
        return new LeaderboardDTO(monday, sunday, entries, new LeaderboardDTO.Me(myRank, mine));
    }

    private void completeTasks(Long userId) {
        LocalDate day = today();
        for (TaskDef task : TASKS) {
            if (events.countByUserIdAndSourceAndAwardedOn(userId, task.source(), day) >= task.target()) {
                award(userId, TASK_BONUS, "task:" + task.code() + ":" + day, task.reward());
            }
        }
    }

    /** Returns false when this reference was already paid. */
    private boolean award(Long userId, String source, String refKey, int amount) {
        if (events.existsByUserIdAndRefKey(userId, refKey)) {
            return false;
        }
        events.save(XpEvent.builder().userId(userId).source(source).refKey(refKey).amount(amount)
                .awardedOn(today()).build());
        return true;
    }
}
