package com.example.japanweb.controller;

import com.example.japanweb.dto.common.ApiResponse;
import com.example.japanweb.dto.request.lecturer.ExamReviewRequest;
import com.example.japanweb.dto.response.lecturer.ExamReviewDetailDTO;
import com.example.japanweb.dto.response.lecturer.ExamReviewItemDTO;
import com.example.japanweb.entity.User;
import com.example.japanweb.service.ExamReviewService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Content validation by a Japanese lecturer. Administrators assign the role but cannot approve content. */
@RestController
@RequestMapping("/api/v1/lecturer")
@PreAuthorize("hasRole('LECTURER')")
@RequiredArgsConstructor
public class LecturerController {

    private final ExamReviewService examReviewService;

    @GetMapping("/exams")
    public ApiResponse<List<ExamReviewItemDTO>> getExams() {
        return ApiResponse.success(examReviewService.getExams());
    }

    @GetMapping("/exams/{examId}")
    public ApiResponse<ExamReviewDetailDTO> getExam(@PathVariable Long examId) {
        return ApiResponse.success(examReviewService.getExam(examId));
    }

    @PostMapping("/exams/{examId}/review")
    public ApiResponse<ExamReviewItemDTO> review(
            @PathVariable Long examId,
            @Valid @RequestBody ExamReviewRequest request,
            @AuthenticationPrincipal User lecturer
    ) {
        return ApiResponse.success(examReviewService.review(examId, request, lecturer.getUsername()));
    }
}
