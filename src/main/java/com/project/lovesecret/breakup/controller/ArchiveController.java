package com.project.lovesecret.breakup.controller;

import com.project.lovesecret.breakup.api.ArchiveItemType;
import com.project.lovesecret.breakup.dto.ArchiveItemResponse;
import com.project.lovesecret.breakup.dto.ArchiveResponse;
import com.project.lovesecret.breakup.dto.ArchiveSummaryResponse;
import com.project.lovesecret.breakup.service.ArchiveService;
import com.project.lovesecret.common.security.AuthenticatedUser;
import com.project.lovesecret.common.web.PageResponse;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Archives ("Kỷ niệm", BR-BR-4…7): read-only, no couple needed. Someone else's archive: 404. */
@RestController
@RequestMapping("/api/archives")
public class ArchiveController {

    private final ArchiveService service;

    public ArchiveController(ArchiveService service) {
        this.service = service;
    }

    @GetMapping
    public PageResponse<ArchiveSummaryResponse> list(
            @AuthenticationPrincipal AuthenticatedUser me, @RequestParam(required = false) String cursor) {
        return service.list(me.id(), cursor);
    }

    @GetMapping("/{id}")
    public ArchiveResponse get(@AuthenticationPrincipal AuthenticatedUser me, @PathVariable long id) {
        return service.get(me.id(), id);
    }

    @GetMapping("/{id}/items")
    public PageResponse<ArchiveItemResponse> items(
            @AuthenticationPrincipal AuthenticatedUser me,
            @PathVariable long id,
            @RequestParam ArchiveItemType type,
            @RequestParam(required = false) String cursor) {
        return service.items(me.id(), id, type, cursor);
    }
}
