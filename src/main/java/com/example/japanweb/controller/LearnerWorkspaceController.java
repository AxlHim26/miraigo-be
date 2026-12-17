package com.example.japanweb.controller;

import com.example.japanweb.dto.common.ApiResponse;
import com.example.japanweb.dto.request.learning.WorkspaceRequests.*;
import com.example.japanweb.dto.request.learning.WorkspaceRequests.Thread;
import com.example.japanweb.entity.User;
import com.example.japanweb.service.LearnerWorkspaceService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/me")
@RequiredArgsConstructor
@Validated
public class LearnerWorkspaceController {
    private final LearnerWorkspaceService service;
    @GetMapping("/profile")
    public ApiResponse<?> profile(@AuthenticationPrincipal User u) { return ApiResponse.success(service.profile(u.getId())); }
    @PutMapping("/profile")
    public ApiResponse<?> profile(@AuthenticationPrincipal User u,@Valid @RequestBody Profile p) { return ApiResponse.success(service.profile(u.getId(),p)); }
    @GetMapping("/resources")
    public ApiResponse<?> resources(@AuthenticationPrincipal User u,@RequestParam(required=false) String skill,
        @RequestParam(defaultValue="100") @Min(1) @Max(200) int limit,@RequestParam(defaultValue="0") @Min(0) int offset) {
        return ApiResponse.success(service.resources(u.getId(),skill,limit,offset));
    }
    @PostMapping("/resources")
    public ApiResponse<?> resource(@AuthenticationPrincipal User u,@Valid @RequestBody Resource r) { return ApiResponse.success(service.createResource(u,r)); }
    @GetMapping("/progress")
    public ApiResponse<?> progress(@AuthenticationPrincipal User u) { return ApiResponse.success(service.progress(u.getId())); }
    @PutMapping("/progress/{id}")
    public ApiResponse<?> progress(@AuthenticationPrincipal User u,@PathVariable UUID id,@Valid @RequestBody Progress p) {
        return ApiResponse.success(service.progress(u.getId(),id,p));
    }
    public record KnownWord(boolean known) {}
    @GetMapping("/word-marks")
    public ApiResponse<?> marks(@AuthenticationPrincipal User u) { return ApiResponse.success(service.wordMarks(u.getId())); }
    @PutMapping("/word-marks/{set}/{word}")
    public ApiResponse<?> mark(@AuthenticationPrincipal User u,@PathVariable String set,@PathVariable String word,@RequestBody KnownWord body) {
        service.wordMark(u.getId(),set,word,body.known()); return ApiResponse.success(null);
    }
    @GetMapping("/bookmarks")
    public ApiResponse<?> bookmarks(@AuthenticationPrincipal User u) { return ApiResponse.success(service.bookmarks(u.getId())); }
    @PutMapping("/bookmarks/{id}")
    public ApiResponse<?> bookmark(@AuthenticationPrincipal User u,@PathVariable UUID id) { service.bookmark(u.getId(),id,true); return ApiResponse.success(null); }
    @DeleteMapping("/bookmarks/{id}")
    public ApiResponse<?> unbookmark(@AuthenticationPrincipal User u,@PathVariable UUID id) { service.bookmark(u.getId(),id,false); return ApiResponse.success(null); }
    @PutMapping("/study-sessions/{id}")
    public ApiResponse<?> session(@AuthenticationPrincipal User u,@PathVariable UUID id,@Valid @RequestBody Session s) { service.session(u.getId(),id,s); return ApiResponse.success(null); }
    @GetMapping("/study-days")
    public ApiResponse<?> days(@AuthenticationPrincipal User u,@RequestParam(defaultValue="Asia/Ho_Chi_Minh") String timeZone) { return ApiResponse.success(service.studyDays(u.getId(),timeZone)); }
    @PutMapping("/practice-attempts/{id}")
    public ApiResponse<?> attempt(@AuthenticationPrincipal User u,@PathVariable UUID id,@Valid @RequestBody Attempt a) { return ApiResponse.success(service.attempt(u.getId(),id,a)); }
    @GetMapping("/practice-attempts")
    public ApiResponse<?> attempts(@AuthenticationPrincipal User u,@RequestParam(defaultValue="50") @Min(1) @Max(200) int limit,
        @RequestParam(defaultValue="0") @Min(0) int offset) { return ApiResponse.success(service.attempts(u.getId(),limit,offset)); }
    @GetMapping("/practice-attempts/{id}/answers")
    public ApiResponse<?> answers(@AuthenticationPrincipal User u,@PathVariable UUID id) { return ApiResponse.success(service.answers(u.getId(),id)); }
    private static final String STATE_NAME = "^[a-z0-9][a-z0-9-]{0,59}$";
    private static final String ITEM_KEY = "^[A-Za-z0-9][A-Za-z0-9._:-]{0,199}$";
    @GetMapping("/state/{name}")
    public ApiResponse<?> state(@AuthenticationPrincipal User u,@PathVariable @Pattern(regexp=STATE_NAME) String name) {
        return ApiResponse.success(service.state(u.getId(),name));
    }
    @PutMapping("/state/{name}")
    public ApiResponse<?> state(@AuthenticationPrincipal User u,@PathVariable @Pattern(regexp=STATE_NAME) String name,
        @RequestBody com.fasterxml.jackson.databind.JsonNode value) {
        return ApiResponse.success(service.state(u.getId(),name,value));
    }
    @DeleteMapping("/state/{name}")
    public ApiResponse<?> deleteState(@AuthenticationPrincipal User u,@PathVariable @Pattern(regexp=STATE_NAME) String name) {
        service.deleteState(u.getId(),name); return ApiResponse.success(null);
    }
    @GetMapping("/saved-items")
    public ApiResponse<?> savedItems(@AuthenticationPrincipal User u) { return ApiResponse.success(service.savedItems(u.getId())); }
    @PutMapping("/saved-items/{key}")
    public ApiResponse<?> saveItem(@AuthenticationPrincipal User u,@PathVariable @Pattern(regexp=ITEM_KEY) String key) {
        service.savedItem(u.getId(),key,true); return ApiResponse.success(null);
    }
    @DeleteMapping("/saved-items/{key}")
    public ApiResponse<?> unsaveItem(@AuthenticationPrincipal User u,@PathVariable @Pattern(regexp=ITEM_KEY) String key) {
        service.savedItem(u.getId(),key,false); return ApiResponse.success(null);
    }
    @GetMapping("/playlists")
    public ApiResponse<?> playlists(@AuthenticationPrincipal User u) { return ApiResponse.success(service.playlists(u.getId())); }
    @PutMapping("/playlists/{id}")
    public ApiResponse<?> playlist(@AuthenticationPrincipal User u,@PathVariable UUID id,@Valid @RequestBody Playlist p) { return ApiResponse.success(service.playlist(u.getId(),id,p)); }
    @DeleteMapping("/playlists/{id}")
    public ApiResponse<?> deletePlaylist(@AuthenticationPrincipal User u,@PathVariable UUID id) { service.deletePlaylist(u.getId(),id); return ApiResponse.success(null); }
    @GetMapping("/playlists/{id}/items")
    public ApiResponse<?> items(@AuthenticationPrincipal User u,@PathVariable UUID id) { return ApiResponse.success(service.playlistItems(u.getId(),id)); }
    @PutMapping("/playlists/{id}/items")
    public ApiResponse<?> items(@AuthenticationPrincipal User u,@PathVariable UUID id,@Valid @RequestBody PlaylistItems p) { service.playlistItems(u.getId(),id,p); return ApiResponse.success(null); }
    @GetMapping("/ai/settings")
    public ApiResponse<?> aiSettings(@AuthenticationPrincipal User u) { return ApiResponse.success(service.aiSettings(u.getId())); }
    @PutMapping("/ai/settings")
    public ApiResponse<?> aiSettings(@AuthenticationPrincipal User u,@Valid @RequestBody AiSettings s) { return ApiResponse.success(service.aiSettings(u.getId(),s)); }
    @GetMapping("/ai/threads")
    public ApiResponse<?> threads(@AuthenticationPrincipal User u,@RequestParam(defaultValue="50") @Min(1) @Max(200) int limit,
        @RequestParam(defaultValue="0") @Min(0) int offset) { return ApiResponse.success(service.threads(u.getId(),limit,offset)); }
    @PutMapping("/ai/threads/{id}")
    public ApiResponse<?> thread(@AuthenticationPrincipal User u,@PathVariable UUID id,@Valid @RequestBody Thread t) { return ApiResponse.success(service.thread(u.getId(),id,t)); }
    @DeleteMapping("/ai/threads/{id}")
    public ApiResponse<?> deleteThread(@AuthenticationPrincipal User u,@PathVariable UUID id) { service.deleteThread(u.getId(),id); return ApiResponse.success(null); }
    @GetMapping("/ai/threads/{id}/messages")
    public ApiResponse<?> messages(@AuthenticationPrincipal User u,@PathVariable UUID id,
        @RequestParam(defaultValue="100") @Min(1) @Max(200) int limit,@RequestParam(defaultValue="0") @Min(0) int offset) { return ApiResponse.success(service.messages(u.getId(),id,limit,offset)); }
    @PutMapping("/ai/threads/{id}/messages/{message}")
    public ApiResponse<?> message(@AuthenticationPrincipal User u,@PathVariable UUID id,@PathVariable UUID message,@Valid @RequestBody Message m) { service.message(u.getId(),id,message,m); return ApiResponse.success(null); }
    @GetMapping("/ai/threads/{id}/calls")
    public ApiResponse<?> calls(@AuthenticationPrincipal User u,@PathVariable UUID id) { return ApiResponse.success(service.calls(u.getId(),id)); }
    @PutMapping("/ai/threads/{id}/calls/{call}")
    public ApiResponse<?> call(@AuthenticationPrincipal User u,@PathVariable UUID id,@PathVariable UUID call,@Valid @RequestBody Call c) { service.call(u.getId(),id,call,c); return ApiResponse.success(null); }
}
