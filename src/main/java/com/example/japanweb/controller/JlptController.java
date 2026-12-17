package com.example.japanweb.controller;

import com.example.japanweb.dto.common.ApiResponse;
import com.example.japanweb.dto.request.jlpt.JlptSaveAnswersRequest;
import com.example.japanweb.dto.response.jlpt.*;
import com.example.japanweb.entity.User;
import com.example.japanweb.service.JlptService;
import com.example.japanweb.service.JlptImportService;
import com.example.japanweb.service.ai.JlptAiExamService;
import com.example.japanweb.dto.request.jlpt.JlptCommunityExamImportRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/jlpt")
@RequiredArgsConstructor
public class JlptController {

    private final JlptService jlptService;
    private final JlptImportService jlptImportService;
    private final JlptAiExamService jlptAiExamService;

    public record GenerateExamRequest(@jakarta.validation.constraints.NotNull @jakarta.validation.constraints.Pattern(regexp = "N[1-5]") String level) {}

    @GetMapping("/exams")
    public ApiResponse<List<JlptExamListItemDTO>> getExams() {
        return ApiResponse.success(jlptService.getPublishedExams());
    }

    @GetMapping("/exams/{examId}")
    public ApiResponse<JlptExamDetailDTO> getExamDetail(@PathVariable Long examId) {
        return ApiResponse.success(jlptService.getExamDetail(examId));
    }

    @PostMapping("/exams/{examId}/attempts")
    public ApiResponse<JlptStartAttemptResponseDTO> startAttempt(
            @PathVariable Long examId,
            @AuthenticationPrincipal User user
    ) {
        return ApiResponse.success(jlptService.startAttempt(examId, user.getId()));
    }

    @PostMapping("/attempts/{attemptId}/sections/{sectionId}/start")
    public ApiResponse<JlptSectionAttemptDTO> startSectionAttempt(
            @PathVariable Long attemptId,
            @PathVariable Long sectionId,
            @AuthenticationPrincipal User user
    ) {
        return ApiResponse.success(jlptService.startSectionAttempt(attemptId, sectionId, user.getId()));
    }

    @PostMapping("/attempts/{attemptId}/sections/{sectionId}/submit")
    public ApiResponse<JlptSectionAttemptDTO> submitSectionAttempt(
            @PathVariable Long attemptId,
            @PathVariable Long sectionId,
            @AuthenticationPrincipal User user
    ) {
        return ApiResponse.success(jlptService.submitSectionAttempt(attemptId, sectionId, user.getId()));
    }

    @GetMapping("/attempts/{attemptId}")
    public ApiResponse<JlptStartAttemptResponseDTO> getAttemptSession(
            @PathVariable Long attemptId,
            @AuthenticationPrincipal User user
    ) {
        return ApiResponse.success(jlptService.getAttemptSession(attemptId, user.getId()));
    }

    @PatchMapping("/attempts/{attemptId}/answers")
    public ApiResponse<JlptSaveAnswersResponseDTO> saveAnswers(
            @PathVariable Long attemptId,
            @AuthenticationPrincipal User user,
            @Valid @RequestBody JlptSaveAnswersRequest request
    ) {
        return ApiResponse.success(jlptService.saveAnswers(attemptId, user.getId(), request));
    }

    @PostMapping("/attempts/{attemptId}/submit")
    public ApiResponse<JlptSubmitAttemptResponseDTO> submitAttempt(
            @PathVariable Long attemptId,
            @AuthenticationPrincipal User user
    ) {
        return ApiResponse.success(jlptService.submitAttempt(attemptId, user.getId()));
    }

    @GetMapping("/attempts/{attemptId}/result")
    public ApiResponse<JlptAttemptResultDTO> getResult(
            @PathVariable Long attemptId,
            @AuthenticationPrincipal User user
    ) {
        return ApiResponse.success(jlptService.getAttemptResult(attemptId, user.getId()));
    }

    @GetMapping("/attempts/history")
    public ApiResponse<List<JlptAttemptSummaryDTO>> getAttemptHistory(@AuthenticationPrincipal User user) {
        return ApiResponse.success(jlptService.getAttemptHistory(user.getId()));
    }

    @GetMapping("/practice")
    public ApiResponse<List<JlptQuestionDTO>> getPracticeQuestions(
            @RequestParam String level,
            @RequestParam String sectionType,
            @RequestParam(defaultValue = "10") int limit
    ) {
        return ApiResponse.success(jlptService.getPracticeQuestions(level, sectionType, limit));
    }

    @PostMapping("/placement")
    public ApiResponse<String> evaluatePlacementTest(@Valid @RequestBody JlptSaveAnswersRequest request) {
        return ApiResponse.success(jlptService.evaluatePlacementTest(request));
    }

    @PostMapping("/community-exams/import")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<JlptParsedExamImportResultDTO> importCommunityExam(
            @Valid @RequestBody JlptCommunityExamImportRequest request) {
        JlptParsedExamImportResultDTO result = jlptImportService.importCommunityExam(request);
        String message = String.format("Community exam imported: %d sections, %d questions",
                result.getImportedSections(), result.getImportedQuestions());
        return ApiResponse.success(result, message);
    }

    /** Starts writing a mock exam with AI; poll the job until it is DONE (examId) or FAILED. */
    @PostMapping("/community-exams/generate")
    @PreAuthorize("hasAnyRole('ADMIN','LECTURER')")
    public ApiResponse<JlptAiExamService.Job> generateCommunityExam(@AuthenticationPrincipal User user,
            @Valid @RequestBody GenerateExamRequest request) {
        return ApiResponse.success(jlptAiExamService.start(user.getId(), request.level()));
    }

    @GetMapping("/community-exams/generate/{jobId}")
    @PreAuthorize("hasAnyRole('ADMIN','LECTURER')")
    public ApiResponse<JlptAiExamService.Job> generationStatus(@AuthenticationPrincipal User user,
            @PathVariable java.util.UUID jobId) {
        return ApiResponse.success(jlptAiExamService.get(user.getId(), jobId));
    }
}
