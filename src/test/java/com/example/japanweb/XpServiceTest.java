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
}
