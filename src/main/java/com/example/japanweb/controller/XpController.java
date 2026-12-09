package com.example.japanweb.controller;

import com.example.japanweb.dto.common.ApiResponse;
import com.example.japanweb.dto.response.xp.XpSummaryDTO;
import com.example.japanweb.entity.User;
import com.example.japanweb.service.XpService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/xp")
@RequiredArgsConstructor
public class XpController {

    private final XpService xpService;

    /** Level, experience and today's tasks for the logged-in learner. */
    @GetMapping("/summary")
    public ApiResponse<XpSummaryDTO> summary(@AuthenticationPrincipal User user) {
        return ApiResponse.success(xpService.summary(user.getId()));
    }
}
