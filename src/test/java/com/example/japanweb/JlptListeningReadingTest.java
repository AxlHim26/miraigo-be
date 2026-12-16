package com.example.japanweb;

import com.example.japanweb.dto.request.jlpt.JlptParsedExamImportRequest;
import com.example.japanweb.entity.JlptContentStatus;
import com.example.japanweb.entity.JlptExam;
import com.example.japanweb.entity.JlptSection;
import com.example.japanweb.entity.JlptSectionType;
import com.example.japanweb.repository.JlptExamRepository;
import com.example.japanweb.repository.JlptQuestionRepository;
import com.example.japanweb.repository.JlptSectionRepository;
import com.example.japanweb.service.JlptImportService;
import com.example.japanweb.service.impl.JlptFuriganaRefresher;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

import java.io.File;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
class JlptListeningReadingTest {

    private static final String CODE = "N5-MOCK-1";

    @Autowired private JlptImportService importService;
    @Autowired private JlptExamRepository examRepository;
    @Autowired private JlptSectionRepository sectionRepository;
    @Autowired private JlptQuestionRepository questionRepository;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JlptFuriganaRefresher furiganaRefresher;

    @Test
    void mockExamHasReadingPassagesAndListeningAudio() {
        Long examId = examRepository.findByCode(CODE).orElseThrow().getId();
        List<JlptSection> sections = sectionRepository.findByExamIdOrderBySectionOrderAsc(examId);

        assertThat(sections).extracting(JlptSection::getSectionType)
                .contains(JlptSectionType.READING_COMPREHENSION, JlptSectionType.LISTENING);

        JlptSection listening = of(sections, JlptSectionType.LISTENING);
        assertThat(questionRepository.findBySectionIdInOrderByQuestionNumberAsc(List.of(listening.getId())))
                .isNotEmpty()
                .allSatisfy(q -> assertThat(q.getAudioUrl()).startsWith("/audio/jlpt/" + CODE + "/"));

        JlptSection reading = of(sections, JlptSectionType.READING_COMPREHENSION);
        assertThat(questionRepository.findBySectionIdInOrderByQuestionNumberAsc(List.of(reading.getId())))
                .isNotEmpty()
                .allSatisfy(q -> assertThat(q.getPassageText()).isNotBlank());
    }

    @Test
    void addingMissingSectionsOnlyFillsTheGaps() throws Exception {
        var full = objectMapper.readValue(new File("mock_tests/" + CODE + ".json"),
                JlptParsedExamImportRequest.class);
        full.setExamCode("N5-ADD-TEST");
        Long examId = examRepository.save(JlptExam.builder()
                .code("N5-ADD-TEST").title("Add test").level("N5")
                .examYear(2026).examMonth(1).totalDurationMinutes(90)
                .published(true).contentStatus(JlptContentStatus.DRAFT).build()).getId();

        // An exam that was seeded before listening and reading existed.
        var old = objectMapper.readValue(new File("mock_tests/" + CODE + ".json"),
                JlptParsedExamImportRequest.class);
        old.setExamCode("N5-ADD-TEST");
        old.setSections(old.getSections().stream()
                .filter(s -> s.getType().equals("VOCABULARY") || s.getType().equals("GRAMMAR_READING"))
                .toList());
        importService.importParsedExam(old);
        assertThat(sectionRepository.findByExamIdOrderBySectionOrderAsc(examId)).hasSize(2);

        var result = importService.addMissingSections(full);

        assertThat(result.getImportedSections()).isEqualTo(2);
        assertThat(sectionRepository.findByExamIdOrderBySectionOrderAsc(examId))
                .extracting(JlptSection::getSectionType)
                .containsExactly(JlptSectionType.LANGUAGE_KNOWLEDGE, JlptSectionType.GRAMMAR_KNOWLEDGE,
                        JlptSectionType.READING_COMPREHENSION, JlptSectionType.LISTENING);

        // Running it again changes nothing.
        assertThat(importService.addMissingSections(full).getImportedSections()).isZero();
    }

    @Test
    void furiganaIsAddedToQuestionsSeededWithoutIt() throws Exception {
        var annotated = objectMapper.readValue(new File("mock_tests/N4-MOCK-1.json"), JlptParsedExamImportRequest.class);
        annotated.setExamCode("N4-FURIGANA-TEST");
        var plain = objectMapper.readValue(new File("mock_tests/N4-MOCK-1.json"), JlptParsedExamImportRequest.class);
        plain.setExamCode("N4-FURIGANA-TEST");
        plain.getSections().forEach(section -> section.getProblems().forEach(problem -> problem.getQuestions().forEach(q -> {
            q.setPrompt(JlptFuriganaRefresher.strip(q.getPrompt()));
            q.setPassage(JlptFuriganaRefresher.strip(q.getPassage()));
            q.getOptions().forEach(o -> o.setText(JlptFuriganaRefresher.strip(o.getText())));
        })));
        Long examId = examRepository.save(JlptExam.builder()
                .code("N4-FURIGANA-TEST").title("Furigana test").level("N4")
                .examYear(2026).examMonth(1).totalDurationMinutes(125)
                .published(true).contentStatus(JlptContentStatus.DRAFT).build()).getId();
        importService.importParsedExam(plain);
        var sectionIds = sectionRepository.findByExamIdOrderBySectionOrderAsc(examId).stream().map(JlptSection::getId).toList();
        assertThat(questionRepository.findBySectionIdInOrderByQuestionNumberAsc(sectionIds))
                .noneSatisfy(q -> assertThat(q.getPrompt() + q.getPassageText()).contains("《"));

        assertThat(furiganaRefresher.refresh(examId, annotated)).isPositive();

        var questions = questionRepository.findBySectionIdInOrderByQuestionNumberAsc(sectionIds);
        assertThat(questions).anySatisfy(q -> assertThat(q.getPrompt() + q.getPassageText()).contains("《"));
        // The words themselves are untouched.
        assertThat(questions).allSatisfy(q -> assertThat(JlptFuriganaRefresher.strip(q.getPrompt())).isEqualTo(q.getPrompt().replaceAll("《[^》]*》", "")));
        // Running it again changes nothing.
        assertThat(furiganaRefresher.refresh(examId, annotated)).isZero();
    }

    private static JlptSection of(List<JlptSection> sections, JlptSectionType type) {
        return sections.stream().filter(s -> s.getSectionType() == type).findFirst().orElseThrow();
    }
}
