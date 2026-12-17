package com.example.japanweb.controller;

import com.example.japanweb.dto.common.ApiResponse;
import com.example.japanweb.dto.request.learning.WorkspaceRequests.Resource;
import com.example.japanweb.entity.User;
import com.example.japanweb.exception.ApiException;
import com.example.japanweb.exception.ErrorCode;
import com.example.japanweb.service.LearnerWorkspaceService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/admin/learning")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
@Validated
public class AdminLearningController {
    private final LearnerWorkspaceService service;
    @GetMapping("/summary")
    public ApiResponse<?> summary() { return ApiResponse.success(service.adminSummary()); }
    @GetMapping("/resources")
    public ApiResponse<?> resources(@RequestParam(required=false) String skill,
        @RequestParam(defaultValue="50") @Min(1) @Max(200) int limit,@RequestParam(defaultValue="0") @Min(0) int offset) {
        return ApiResponse.success(service.resources(null,skill,limit,offset));
    }
    @PostMapping("/resources")
    public ApiResponse<?> save(@AuthenticationPrincipal User user,@RequestBody @Valid Resource resource) {
        if (!resource.source().equals("COURSE") && !resource.source().equals("PACKAGED")) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED,"Only shared course or packaged resources can be managed here");
        }
        return ApiResponse.success(service.createResource(user,resource));
    }
    @GetMapping("/exams")
    public ApiResponse<?> exams() { return ApiResponse.success(service.adminExams()); }
}
