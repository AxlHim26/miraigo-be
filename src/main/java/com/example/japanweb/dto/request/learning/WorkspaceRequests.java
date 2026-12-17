package com.example.japanweb.dto.request.learning;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.*;
import java.util.*;

public final class WorkspaceRequests {
    private WorkspaceRequests() {}
    public record Profile(
        @NotNull @Size(max=100) String name, @NotNull @Size(max=60) String displayName,
        @Past LocalDate birthDate,
        @NotNull @Pattern(regexp="Không công khai|Nam|Nữ|Khác") String gender,
        @NotNull @Size(max=220) String avatar,
        @NotNull @Pattern(regexp="N[1-5]") String currentLevel,
        @NotNull @Pattern(regexp="N[1-5]") String goal,
        @Min(5) @Max(180) int minutes, @Min(1) @Max(365) int streakGoal,
        @NotNull @Pattern(regexp="Theo hệ thống|Sáng|Tối") String theme,
        boolean reminderEnabled,
        @NotNull @Pattern(regexp="(?:[01]\\d|2[0-3]):[0-5]\\d") String reminderTime,
        @NotNull @Size(min=1,max=7) List<@Min(1) @Max(7) Integer> reminderDays,
        @NotNull @Size(max=64) String timeZone) {}
    public record Resource(
        @NotNull @Pattern(regexp="COURSE|PACKAGED|AI|YOUTUBE") String source,
        @NotBlank @Size(max=200) String key,
        @NotNull @Pattern(regexp="COURSE|VOCABULARY|GRAMMAR|KANJI|READING|LISTENING|SPEAKING") String skill,
        @NotBlank @Size(max=255) String title, @Pattern(regexp="N[1-5]") String level,
        Long courseLessonId, @NotNull Map<String,Object> content) {}
    public record Progress(
        @NotNull @Pattern(regexp="STARTED|COMPLETED|MASTERED") String status,
        @DecimalMin("0") double positionSeconds, @Positive Double durationSeconds, Instant nextReviewAt) {}
    public record Session(@NotNull Instant startedAt, @NotNull Instant endedAt,
        @Min(0) @Max(86400) int activeSeconds,
        @NotNull @Pattern(regexp="COURSE|VOCABULARY|GRAMMAR|KANJI|READING|LISTENING|SPEAKING|AI") String skill,
        UUID resourceId) {}
    public record Answer(@NotBlank @Size(max=100) String key, @NotNull @Size(max=10000) String text, boolean correct) {}
    public record Attempt(@NotNull UUID resourceId,
        @NotNull @Pattern(regexp="QUIZ|DICTATION|FLASHCARD|SHADOWING|PRONUNCIATION|READING") String mode,
        @NotNull Instant startedAt, @NotNull Instant submittedAt,
        @NotEmpty @Size(max=1000) List<@Valid Answer> answers, @NotNull Map<String,Object> feedback) {}
    public record Playlist(@NotBlank @Size(max=100) String name) {}
    public record PlaylistItems(@NotNull @Size(max=500) List<UUID> resources) {}
    public record AiSettings(@NotNull @Pattern(regexp="N[1-5]") String level,
        @NotNull @Size(max=20) List<@NotBlank @Size(max=100) String> topics,
        boolean furigana, boolean translation, boolean autoCorrect) {}
    public record Thread(@NotBlank @Size(max=200) String title, @NotNull @Pattern(regexp="N[1-5]") String level) {}
    public record Message(@NotNull @Pattern(regexp="assistant|user") String role, @NotBlank @Size(max=10000) String content) {}
    public record Call(@Min(0) @Max(86400) int durationSeconds, @Min(0) int turns,
        @DecimalMin("0") @DecimalMax("100") Double average,
        @Size(max=5000) String best, @Size(max=5000) String tip) {}
}
