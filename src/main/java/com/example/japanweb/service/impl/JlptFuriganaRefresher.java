package com.example.japanweb.service.impl;

import com.example.japanweb.dto.request.jlpt.JlptParsedExamImportRequest;
import com.example.japanweb.entity.JlptQuestion;
import com.example.japanweb.entity.JlptQuestionOption;
import com.example.japanweb.entity.JlptSection;
import com.example.japanweb.repository.JlptQuestionOptionRepository;
import com.example.japanweb.repository.JlptQuestionRepository;
import com.example.japanweb.repository.JlptSectionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Brings furigana (漢字《かんじ》) from the mock exam JSON into questions that were seeded before it existed.
 *
 * A stored question is matched to a JSON question only when its text equals the JSON text with the readings
 * removed, so a question a lecturer edited is never overwritten, and running it again changes nothing.
 */
@Component
@RequiredArgsConstructor
public class JlptFuriganaRefresher {

    private static final Pattern RUBY = Pattern.compile("([\\u3400-\\u9fff々〆]+)《[^》]*》");

    private final JlptSectionRepository sectionRepository;
    private final JlptQuestionRepository questionRepository;
    private final JlptQuestionOptionRepository optionRepository;

    public static String strip(String text) {
        return text == null ? null : RUBY.matcher(text).replaceAll("$1");
    }

    /** @return how many questions gained furigana */
    @Transactional
    public int refresh(Long examId, JlptParsedExamImportRequest request) {
        Map<String, JlptParsedExamImportRequest.ParsedQuestion> byContent = new HashMap<>();
        Map<String, Integer> seen = new HashMap<>();
        for (var section : request.getSections()) {
            for (var problem : section.getProblems() == null ? List.<JlptParsedExamImportRequest.ParsedProblem>of() : section.getProblems()) {
                for (var question : problem.getQuestions() == null ? List.<JlptParsedExamImportRequest.ParsedQuestion>of() : problem.getQuestions()) {
                    String key = contentKey(question.getPrompt(), question.getPassage(),
                            question.getOptions() == null ? List.of() : question.getOptions().stream().map(o -> o.getText()).toList());
                    seen.merge(key, 1, Integer::sum);
                    byContent.put(key, question);
                }
            }
        }
        // Identical questions cannot be told apart, so leave those alone.
        seen.forEach((key, count) -> { if (count > 1) byContent.remove(key); });

        List<Long> sectionIds = sectionRepository.findByExamIdOrderBySectionOrderAsc(examId).stream().map(JlptSection::getId).toList();
        if (sectionIds.isEmpty()) return 0;
        List<JlptQuestion> questions = questionRepository.findBySectionIdInOrderByQuestionNumberAsc(sectionIds);
        Map<Long, List<JlptQuestionOption>> options = new HashMap<>();
        for (JlptQuestionOption option : optionRepository.findByQuestionIdInOrderByQuestionIdAscOptionOrderAsc(
                questions.stream().map(JlptQuestion::getId).toList())) {
            options.computeIfAbsent(option.getQuestion().getId(), id -> new ArrayList<>()).add(option);
        }

        int updated = 0;
        for (JlptQuestion stored : questions) {
            List<JlptQuestionOption> storedOptions = options.getOrDefault(stored.getId(), List.of());
            var source = byContent.get(contentKey(stored.getPrompt(), stored.getPassageText(),
                    storedOptions.stream().map(JlptQuestionOption::getOptionText).toList()));
            if (source == null) continue;
            boolean changed = false;
            if (!Objects.equals(stored.getPrompt(), source.getPrompt())) { stored.setPrompt(source.getPrompt()); changed = true; }
            if (source.getPassage() != null && !Objects.equals(stored.getPassageText(), source.getPassage())) { stored.setPassageText(source.getPassage()); changed = true; }
            for (JlptQuestionOption option : storedOptions) {
                for (var candidate : source.getOptions()) {
                    if (Objects.equals(candidate.getKey(), option.getOptionKey()) && !Objects.equals(option.getOptionText(), candidate.getText())) {
                        option.setOptionText(candidate.getText());
                        changed = true;
                    }
                }
            }
            if (changed) updated++;
        }
        return updated;
    }

    private static String contentKey(String prompt, String passage, List<String> optionTexts) {
        StringBuilder key = new StringBuilder(String.valueOf(strip(prompt))).append('\u0001').append(String.valueOf(strip(passage)));
        for (String text : optionTexts) key.append('\u0001').append(strip(text));
        return key.toString();
    }
}
