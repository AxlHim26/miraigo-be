package com.example.japanweb.service.impl;

import com.example.japanweb.dto.request.lecturer.ExamReviewRequest;
import com.example.japanweb.dto.response.lecturer.ExamReviewDetailDTO;
import com.example.japanweb.dto.response.lecturer.ExamReviewItemDTO;
import com.example.japanweb.entity.JlptAnswerKey;
import com.example.japanweb.entity.JlptContentStatus;
import com.example.japanweb.entity.JlptExam;
import com.example.japanweb.entity.JlptQuestion;
import com.example.japanweb.entity.JlptQuestionOption;
import com.example.japanweb.entity.JlptReviewStatus;
import com.example.japanweb.entity.JlptSection;
import com.example.japanweb.exception.ApiException;
import com.example.japanweb.exception.ErrorCode;
import com.example.japanweb.repository.JlptAnswerKeyRepository;
import com.example.japanweb.repository.JlptExamRepository;
import com.example.japanweb.repository.JlptQuestionOptionRepository;
import com.example.japanweb.repository.JlptQuestionRepository;
import com.example.japanweb.repository.JlptSectionRepository;
import com.example.japanweb.service.ExamReviewService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ExamReviewServiceImpl implements ExamReviewService {

    private final JlptExamRepository examRepository;
    private final JlptSectionRepository sectionRepository;
    private final JlptQuestionRepository questionRepository;
    private final JlptQuestionOptionRepository optionRepository;
    private final JlptAnswerKeyRepository answerKeyRepository;

    /** Exams with content, those waiting for a decision first. */
    @Override
    @Transactional(readOnly = true)
    public List<ExamReviewItemDTO> getExams() {
        return examRepository.findByContentStatus(JlptContentStatus.COMPLETE).stream()
                .sorted(Comparator.comparing((JlptExam exam) -> exam.getReviewStatus() != JlptReviewStatus.PENDING)
                        .thenComparing(JlptExam::getLevel, Comparator.reverseOrder())
                        .thenComparing(JlptExam::getTitle))
                .map(exam -> toItem(exam, questionsOf(sectionsOf(exam.getId())).size()))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public ExamReviewDetailDTO getExam(Long examId) {
        JlptExam exam = reviewable(examId);
        List<JlptSection> sections = sectionsOf(examId);
        List<JlptQuestion> questions = questionsOf(sections);
        List<Long> questionIds = questions.stream().map(JlptQuestion::getId).toList();

        Map<Long, List<JlptQuestionOption>> options = optionRepository
                .findByQuestionIdInOrderByQuestionIdAscOptionOrderAsc(questionIds).stream()
                .collect(Collectors.groupingBy(option -> option.getQuestion().getId()));
        Map<Long, JlptAnswerKey> keys = answerKeyRepository.findByQuestionIdIn(questionIds).stream()
                .collect(Collectors.toMap(key -> key.getQuestion().getId(), Function.identity()));

        List<ExamReviewDetailDTO.Section> sectionViews = sections.stream()
                .map(section -> new ExamReviewDetailDTO.Section(section.getId(), section.getTitle(), questions.stream()
                        .filter(question -> question.getSection().getId().equals(section.getId()))
                        .map(question -> new ExamReviewDetailDTO.Question(
                                question.getId(),
                                question.getQuestionNumber(),
                                question.getPrompt(),
                                question.getPassageText(),
                                question.getAudioUrl(),
                                options.getOrDefault(question.getId(), List.of()).stream()
                                        .map(option -> new ExamReviewDetailDTO.Option(option.getOptionKey(), option.getOptionText()))
                                        .toList(),
                                keys.containsKey(question.getId()) ? keys.get(question.getId()).getCorrectOptionKey() : null,
                                question.getExplanation()))
                        .toList()))
                .toList();

        return new ExamReviewDetailDTO(toItem(exam, questions.size()), sectionViews);
    }

    @Override
    @Transactional
    public ExamReviewItemDTO review(Long examId, ExamReviewRequest request, String reviewer) {
        String comment = StringUtils.hasText(request.comment()) ? request.comment().trim() : null;
        if (request.decision() == JlptReviewStatus.PENDING) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "The decision must be APPROVED or REJECTED");
        }
        if (request.decision() == JlptReviewStatus.REJECTED && comment == null) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "A rejection needs a comment");
        }

        JlptExam exam = reviewable(examId);
        exam.setReviewStatus(request.decision());
        exam.setReviewComment(comment);
        exam.setReviewedBy(reviewer);
        exam.setReviewedAt(LocalDateTime.now());
        return toItem(examRepository.save(exam), questionsOf(sectionsOf(examId)).size());
    }

    private JlptExam reviewable(Long examId) {
        return examRepository.findById(examId)
                .filter(exam -> exam.getContentStatus() == JlptContentStatus.COMPLETE)
                .orElseThrow(() -> new ApiException(ErrorCode.JLPT_EXAM_NOT_FOUND));
    }

    private List<JlptSection> sectionsOf(Long examId) {
        return sectionRepository.findByExamIdOrderBySectionOrderAsc(examId);
    }

    private List<JlptQuestion> questionsOf(List<JlptSection> sections) {
        return questionRepository.findBySectionIdInOrderByQuestionNumberAsc(sections.stream().map(JlptSection::getId).toList());
    }

    private ExamReviewItemDTO toItem(JlptExam exam, long questionCount) {
        return new ExamReviewItemDTO(exam.getId(), exam.getCode(), exam.getTitle(), exam.getLevel(), questionCount,
                exam.getReviewStatus(), exam.getReviewComment(), exam.getReviewedBy(), exam.getReviewedAt());
    }
}
