package com.example.japanweb;

import com.example.japanweb.entity.JlptSectionType;
import com.example.japanweb.service.JlptScoring;
import com.example.japanweb.service.JlptScoring.Points;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static com.example.japanweb.entity.JlptSectionType.GRAMMAR_KNOWLEDGE;
import static com.example.japanweb.entity.JlptSectionType.LANGUAGE_KNOWLEDGE;
import static com.example.japanweb.entity.JlptSectionType.LISTENING;
import static com.example.japanweb.entity.JlptSectionType.READING_COMPREHENSION;
import static org.assertj.core.api.Assertions.assertThat;

class JlptScoringTest {

    private static Map<JlptSectionType, Points> full(int vocabulary, int grammar, int reading, int listening) {
        return Map.of(LANGUAGE_KNOWLEDGE, new Points(vocabulary, 20), GRAMMAR_KNOWLEDGE, new Points(grammar, 20),
                READING_COMPREHENSION, new Points(reading, 20), LISTENING, new Points(listening, 20));
    }

    @Test
    void n5JoinsKnowledgeAndReadingIntoOneSectionOf120() {
        // Weak vocabulary alone does not fail: the minimum of 38 applies to the joined section.
        JlptScoring.Result result = JlptScoring.score("N5", full(2, 14, 14, 10));

        assertThat(result.groups()).extracting(JlptScoring.Group::code, JlptScoring.Group::score, JlptScoring.Group::maxScore)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("KNOWLEDGE_READING", 60, 120),
                        org.assertj.core.groups.Tuple.tuple("LISTENING", 30, 60));
        assertThat(result.total()).isEqualTo(90);
        assertThat(result.passMark()).isEqualTo(80);
        assertThat(result.passed()).isTrue();
        assertThat(result.missingParts()).isEmpty();
    }

    @Test
    void aHighTotalStillFailsBelowASectionMinimum() {
        // Listening 18/60 is below 19.
        JlptScoring.Result result = JlptScoring.score("N5", full(20, 20, 20, 6));

        assertThat(result.total()).isEqualTo(138);
        assertThat(result.passed()).isFalse();
    }

    @Test
    void n1ToN3HaveThreeSectionsOf60WithTheirOwnPassMarks() {
        JlptScoring.Result result = JlptScoring.score("N2", full(10, 10, 10, 10));

        assertThat(result.groups()).hasSize(3).allMatch(group -> group.maxScore() == 60 && group.minimum() == 19);
        assertThat(result.total()).isEqualTo(90);
        assertThat(result.passed()).isTrue();
        assertThat(JlptScoring.score("N3", full(10, 10, 10, 10)).passed()).isFalse(); // N3 needs 95
        assertThat(JlptScoring.score("N1", full(10, 10, 10, 10)).passMark()).isEqualTo(100);
    }

    @Test
    void anExamWithoutReadingAndListeningIsJudgedProportionally() {
        Map<JlptSectionType, Points> sections =
                Map.of(LANGUAGE_KNOWLEDGE, new Points(3, 5), GRAMMAR_KNOWLEDGE, new Points(5, 10));

        JlptScoring.Result n5 = JlptScoring.score("N5", sections);

        assertThat(n5.total()).isEqualTo(64);
        assertThat(n5.maxTotal()).isEqualTo(120);
        assertThat(n5.passMark()).isEqualTo(54); // 80 of 180, out of 120
        assertThat(n5.passed()).isTrue();
        assertThat(n5.missingParts()).containsExactly("READING", "LISTENING");
        assertThat(JlptScoring.score("N1", sections).maxTotal()).isEqualTo(60);
    }
}
