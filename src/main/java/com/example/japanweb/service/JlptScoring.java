package com.example.japanweb.service;

import com.example.japanweb.entity.JlptSectionType;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Pass rules of the Japanese-Language Proficiency Test (https://www.jlpt.jp/e/guideline/results.html):
 * a total out of 180 with an overall pass mark, and a minimum in every scoring section. N1 to N3 have
 * three scoring sections of 60; N4 and N5 join language knowledge and reading into one of 120.
 *
 * <p>The real test uses scaled scores from item response theory; here points are proportional to the
 * share of correct answers. A mock exam that lacks some scoring sections is judged on those it has, with
 * the overall pass mark reduced in proportion.
 */
public final class JlptScoring {

    public static final int FULL_SCORE = 180;

    private static final Set<JlptSectionType> KNOWLEDGE =
            EnumSet.of(JlptSectionType.LANGUAGE_KNOWLEDGE, JlptSectionType.GRAMMAR_KNOWLEDGE);
    private static final Set<JlptSectionType> READING =
            EnumSet.of(JlptSectionType.READING, JlptSectionType.READING_COMPREHENSION);
    private static final Set<JlptSectionType> LISTENING = EnumSet.of(JlptSectionType.LISTENING);

    private static final Map<String, Integer> PASS_MARKS = Map.of("N1", 100, "N2", 90, "N3", 95, "N4", 90, "N5", 80);

    /** Weighted points of correct answers out of the points available in one exam section. */
    public record Points(int correct, int available) {
        Points plus(Points other) {
            return new Points(correct + other.correct, available + other.available);
        }
    }

    public record Group(String code, int score, int maxScore, int minimum) {
        public boolean passed() {
            return score >= minimum;
        }
    }

    /** {@code missingParts} names what a real exam has and this one lacks: KNOWLEDGE, READING, LISTENING. */
    public record Result(List<Group> groups, int total, int maxTotal, int passMark, boolean passed,
                         List<String> missingParts) {
    }

    private record Rule(String code, Set<JlptSectionType> types, int maxScore, int minimum) {
    }

    private JlptScoring() {
    }

    private static List<Rule> rules(String level) {
        if ("N1".equals(level) || "N2".equals(level) || "N3".equals(level)) {
            return List.of(new Rule("KNOWLEDGE", KNOWLEDGE, 60, 19), new Rule("READING", READING, 60, 19),
                    new Rule("LISTENING", LISTENING, 60, 19));
        }
        EnumSet<JlptSectionType> combined = EnumSet.copyOf(KNOWLEDGE);
        combined.addAll(READING);
        return List.of(new Rule("KNOWLEDGE_READING", combined, 120, 38), new Rule("LISTENING", LISTENING, 60, 19));
    }

    public static Result score(String level, Map<JlptSectionType, Points> sections) {
        List<Group> groups = new ArrayList<>();
        for (Rule rule : rules(level)) {
            Points points = sum(sections, rule.types());
            if (points.available() > 0) {
                int score = (int) Math.round(rule.maxScore() * (double) points.correct() / points.available());
                groups.add(new Group(rule.code(), score, rule.maxScore(), rule.minimum()));
            }
        }

        List<String> missing = new ArrayList<>();
        if (sum(sections, KNOWLEDGE).available() == 0) missing.add("KNOWLEDGE");
        if (sum(sections, READING).available() == 0) missing.add("READING");
        if (sum(sections, LISTENING).available() == 0) missing.add("LISTENING");

        int total = groups.stream().mapToInt(Group::score).sum();
        int maxTotal = groups.stream().mapToInt(Group::maxScore).sum();
        // Rounded up, so a reduced exam is never easier to pass than the full one.
        int passMark = (PASS_MARKS.getOrDefault(level, 90) * maxTotal + FULL_SCORE - 1) / FULL_SCORE;
        boolean passed = maxTotal > 0 && total >= passMark && groups.stream().allMatch(Group::passed);
        return new Result(List.copyOf(groups), total, maxTotal, passMark, passed, List.copyOf(missing));
    }

    private static Points sum(Map<JlptSectionType, Points> sections, Set<JlptSectionType> types) {
        return types.stream()
                .map(type -> sections.getOrDefault(type, new Points(0, 0)))
                .reduce(new Points(0, 0), Points::plus);
    }
}
