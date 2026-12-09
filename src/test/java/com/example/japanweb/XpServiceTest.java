package com.example.japanweb;

import com.example.japanweb.entity.User;
import com.example.japanweb.repository.UserRepository;
import com.example.japanweb.service.XpService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

import static org.assertj.core.api.Assertions.assertThat;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
class XpServiceTest {

    @Autowired private XpService xpService;
    @Autowired private UserRepository userRepository;

    private Long newUser(String name) {
        return userRepository.save(User.builder().username(name).email(name + "@example.com")
                .passwordHash("unused").build()).getId();
    }

    @Test
    void aNewLearnerStartsAtLevelOneWithOpenTasks() {
        var summary = xpService.summary(newUser("xp-new"));

        assertThat(summary.totalXp()).isZero();
        assertThat(summary.level()).isEqualTo(1);
        assertThat(summary.tasks()).hasSize(3).allSatisfy(task -> {
            assertThat(task.done()).isFalse();
            assertThat(task.progress()).isZero();
        });
    }

    @Test
    void reviewsEarnXpAndFinishingATaskPaysItsBonusOnce() {
        Long user = newUser("xp-review");
        for (long vocab = 1; vocab <= 12; vocab++) {
            xpService.recordVocabReview(user, vocab, false);
        }

        var summary = xpService.summary(user);
        var review = summary.tasks().stream().filter(t -> t.code().equals("REVIEW_WORDS")).findFirst().orElseThrow();

        assertThat(review.done()).isTrue();
        assertThat(review.progress()).isEqualTo(10);
        // 12 reviews at 2 XP plus the 20 XP bonus, paid once.
        assertThat(summary.totalXp()).isEqualTo(12 * 2 + 20);
        assertThat(summary.earnedToday()).isEqualTo(summary.totalXp());
    }

    @Test
    void aWordIsNewOnlyTheFirstTimeAndAnAttemptPaysOnce() {
        Long user = newUser("xp-new-words");
        xpService.recordVocabReview(user, 100L, true);
        xpService.recordVocabReview(user, 100L, true);
        xpService.recordJlptSubmit(user, 7L);
        xpService.recordJlptSubmit(user, 7L);

        var summary = xpService.summary(user);
        assertThat(summary.tasks()).filteredOn(t -> t.code().equals("LEARN_WORDS")).singleElement()
                .satisfies(t -> assertThat(t.progress()).isEqualTo(1));
        // 2 reviews x 2, one new word x 3, one JLPT attempt x 15, and the JLPT task bonus 30.
        assertThat(summary.totalXp()).isEqualTo(4 + 3 + 15 + 30);
    }

    @Test
    void experienceRollsOverIntoTheNextLevel() {
        Long user = newUser("xp-level");
        for (long attempt = 1; attempt <= 14; attempt++) {
            xpService.recordJlptSubmit(user, attempt);
        }
        // 14 x 15 + 30 bonus = 240 XP.
        var summary = xpService.summary(user);
        assertThat(summary.totalXp()).isEqualTo(240);
        assertThat(summary.level()).isEqualTo(2);
        assertThat(summary.xpInLevel()).isEqualTo(40);
    }

    @Test
    void theLeaderboardRanksByWeeklyXpAndLetsTiesShareAPlace() {
        Long first = newUser("lb-first");
        Long tieA = newUser("lb-tie-a");
        Long tieB = newUser("lb-tie-b");
        Long idle = newUser("lb-idle");
        for (long attempt = 1; attempt <= 3; attempt++) {
            xpService.recordJlptSubmit(first, 1000 + attempt); // 3 x 15 + 30 bonus = 75
        }
        xpService.recordJlptSubmit(tieA, 2001L); // 45
        xpService.recordJlptSubmit(tieB, 2002L); // 45

        var board = xpService.leaderboard(tieB, "lb-tie-b");
        var mine = board.entries().stream().filter(e -> e.username().startsWith("lb-")).toList();

        assertThat(mine).extracting("username").containsExactly("lb-first", "lb-tie-a", "lb-tie-b");
        assertThat(mine.get(1).rank()).isEqualTo(mine.get(2).rank());
        assertThat(mine.get(0).rank()).isLessThan(mine.get(1).rank());
        assertThat(mine.get(2).you()).isTrue();
        assertThat(board.me().xp()).isEqualTo(45);
        assertThat(board.me().rank()).isEqualTo(mine.get(1).rank());

        var nobody = xpService.leaderboard(idle, "lb-idle");
        assertThat(nobody.me().rank()).isNull();
        assertThat(nobody.me().xp()).isZero();
        assertThat(nobody.entries()).extracting("username").doesNotContain("lb-idle");
    }
}
