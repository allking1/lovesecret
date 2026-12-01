package com.project.lovesecret.diary.controller;

import com.project.lovesecret.common.security.AuthenticatedUser;
import com.project.lovesecret.common.web.PageResponse;
import com.project.lovesecret.diary.dto.DiaryEntryResponse;
import com.project.lovesecret.diary.dto.EditDiaryEntryRequest;
import com.project.lovesecret.diary.dto.WriteDiaryEntryRequest;
import com.project.lovesecret.diary.service.DiaryService;
import jakarta.validation.Valid;
import java.net.URI;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * The shared diary (SPEC 5.3). Without a couple: {@code 403 NOT_IN_COUPLE}; writes while PAUSED:
 * {@code 409 COUPLE_PAUSED}. Withdrawing deletes the page for good, hence {@code DELETE}.
 */
@RestController
@RequestMapping("/api/diary-entries")
public class DiaryEntryController {

    private final DiaryService service;

    public DiaryEntryController(DiaryService service) {
        this.service = service;
    }

    @PostMapping
    public ResponseEntity<DiaryEntryResponse> write(
            @AuthenticationPrincipal AuthenticatedUser me, @Valid @RequestBody WriteDiaryEntryRequest body) {
        DiaryEntryResponse written = service.write(me.id(), body.content());
        return ResponseEntity.created(URI.create("/api/diary-entries/" + written.id()))
                .body(written);
    }

    /** Newest first (BR-DI-6). */
    @GetMapping
    public PageResponse<DiaryEntryResponse> timeline(
            @AuthenticationPrincipal AuthenticatedUser me, @RequestParam(required = false) String cursor) {
        return service.timeline(me.id(), cursor);
    }

    @GetMapping("/{id}")
    public DiaryEntryResponse get(@AuthenticationPrincipal AuthenticatedUser me, @PathVariable long id) {
        return service.get(me.id(), id);
    }

    @PatchMapping("/{id}")
    public DiaryEntryResponse edit(
            @AuthenticationPrincipal AuthenticatedUser me,
            @PathVariable long id,
            @Valid @RequestBody EditDiaryEntryRequest body) {
        return service.edit(me.id(), id, body.content());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void withdraw(@AuthenticationPrincipal AuthenticatedUser me, @PathVariable long id) {
        service.withdraw(me.id(), id);
    }
}
