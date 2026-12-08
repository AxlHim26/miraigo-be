package com.example.japanweb.service;

import com.example.japanweb.dto.request.lecturer.ExamReviewRequest;
import com.example.japanweb.dto.response.lecturer.ExamReviewDetailDTO;
import com.example.japanweb.dto.response.lecturer.ExamReviewItemDTO;

import java.util.List;

public interface ExamReviewService {

    List<ExamReviewItemDTO> getExams();

    ExamReviewDetailDTO getExam(Long examId);

    ExamReviewItemDTO review(Long examId, ExamReviewRequest request, String reviewer);
}
