package com.example.japanweb.dto.response.jlpt;

import lombok.Builder;
import lombok.Data;

import java.util.List;

@Data
@Builder
public class JlptAttemptResultDTO {
    private Long attemptId;
    private Long examId;
    private String examCode;
    private String examTitle;
    private String level;
    private Integer totalScaledScore;
    private Integer maxScaledScore;
    private Integer passMark;
    private Boolean passed;
    private List<JlptScoreGroupDTO> scoreGroups;
    private List<String> missingParts;
    private List<JlptAttemptSectionResultDTO> sections;
}
