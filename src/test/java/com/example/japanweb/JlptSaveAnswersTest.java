package com.example.japanweb;

import com.example.japanweb.service.JlptService;
import com.example.japanweb.dto.request.jlpt.JlptSaveAnswersRequest;
import com.example.japanweb.entity.JlptContentStatus;
import com.example.japanweb.entity.JlptReviewStatus;
import com.example.japanweb.entity.User;
import com.example.japanweb.repository.JlptExamRepository;
import com.example.japanweb.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Runs against a database created by Hibernate alone, like a fresh installation. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class JlptSaveAnswersTest {

    @Autowired
    private JlptService jlptService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JlptExamRepository examRepository;

    @Test
    void savingAnAnswerTwiceKeepsOnlyTheLatestChoice() {
        Long userId = userRepository.save(User.builder()
                .username("jlpt-save-test")
                .email("jlpt-save-test@example.com")
                .passwordHash("unused")
                .build()).getId();
        // Learners are only offered exams a lecturer has approved.
        var exam = examRepository.findByContentStatus(JlptContentStatus.COMPLETE).get(0);
        exam.setReviewStatus(JlptReviewStatus.APPROVED);
        Long examId = examRepository.save(exam).getId();
        var question = jlptService.getExamDetail(examId).getSections().get(0).getQuestions().get(0);
        Long attemptId = jlptService.startAttempt(examId, userId).getAttemptId();

        save(attemptId, userId, question.getId(), question.getOptions().get(0).getKey());
        save(attemptId, userId, question.getId(), question.getOptions().get(1).getKey());

        assertThat(jlptService.getAttemptSession(attemptId, userId).getAnswers())
                .singleElement()
                .satisfies(answer -> assertThat(answer.getSelectedOptionKey())
                        .isEqualTo(question.getOptions().get(1).getKey()));
    }

    @Test
    void theClockMatchesTheSectionsOfTheExam() {
        Long userId = userRepository.save(User.builder()
                .username("jlpt-clock-test")
                .email("jlpt-clock-test@example.com")
                .passwordHash("unused")
                .build()).getId();
        var exam = examRepository.findByContentStatus(JlptContentStatus.COMPLETE).get(0);
        exam.setReviewStatus(JlptReviewStatus.APPROVED);
        examRepository.save(exam);
        var detail = jlptService.getExamDetail(exam.getId());
        int minutes = detail.getSections().stream().mapToInt(section -> section.getDurationMinutes()).sum();

        var attempt = jlptService.startAttempt(exam.getId(), userId);

        assertThat(detail.getTotalDurationMinutes()).isEqualTo(minutes);
        assertThat(attempt.getTotalDurationMinutes()).isEqualTo(minutes);
        assertThat(attempt.getRemainingSeconds()).isBetween(minutes * 60 - 10, minutes * 60);
    }

    private void save(Long attemptId, Long userId, Long questionId, String optionKey) {
        jlptService.saveAnswers(attemptId, userId, JlptSaveAnswersRequest.builder()
                .answers(List.of(JlptSaveAnswersRequest.AnswerItem.builder()
                        .questionId(questionId)
                        .selectedOptionKey(optionKey)
                        .build()))
                .build());
    }
}
