package com.example.japanweb.service;

import com.example.japanweb.dto.request.jlpt.JlptImportRequest;
import com.example.japanweb.dto.request.jlpt.JlptParsedExamImportRequest;
import com.example.japanweb.dto.response.jlpt.JlptImportResultDTO;
import com.example.japanweb.dto.response.jlpt.JlptParsedExamImportResultDTO;

public interface JlptImportService {

    JlptImportResultDTO importFromManifest(JlptImportRequest request);

    JlptParsedExamImportResultDTO importParsedExam(JlptParsedExamImportRequest request);

    /**
     * Adds only the section types the exam does not have yet, leaving existing
     * sections, questions and attempts untouched. Resets the review status when
     * something was added.
     */
    JlptParsedExamImportResultDTO addMissingSections(JlptParsedExamImportRequest request);

    JlptParsedExamImportResultDTO importCommunityExam(com.example.japanweb.dto.request.jlpt.JlptCommunityExamImportRequest request);
}
