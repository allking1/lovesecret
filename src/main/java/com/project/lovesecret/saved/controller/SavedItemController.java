package com.project.lovesecret.saved.controller;

import com.project.lovesecret.common.security.AuthenticatedUser;
import com.project.lovesecret.common.web.PageResponse;
import com.project.lovesecret.saved.dto.SaveItemRequest;
import com.project.lovesecret.saved.dto.SavedItemResponse;
import com.project.lovesecret.saved.service.SavedItemService;
import jakarta.validation.Valid;
import java.net.URI;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Saved items (SPEC 5.9). Saving and unsaving work while ACTIVE or PAUSED (BR-BR-2); without a couple:
 * {@code 403 NOT_IN_COUPLE}.
 */
@RestController
@RequestMapping("/api/saved-items")
public class SavedItemController {

    private final SavedItemService service;

    public SavedItemController(SavedItemService service) {
        this.service = service;
    }

    @PostMapping
    public ResponseEntity<SavedItemResponse> save(
            @AuthenticationPrincipal AuthenticatedUser me, @Valid @RequestBody SaveItemRequest body) {
        SavedItemResponse saved = service.save(me.id(), body.sourceType(), body.sourceId());
        return ResponseEntity.created(URI.create("/api/saved-items/" + saved.id()))
                .body(saved);
    }

    /** Most recently saved first. */
    @GetMapping
    public PageResponse<SavedItemResponse> list(
            @AuthenticationPrincipal AuthenticatedUser me, @RequestParam(required = false) String cursor) {
        return service.list(me.id(), cursor);
    }

    @GetMapping("/{id}")
    public SavedItemResponse get(@AuthenticationPrincipal AuthenticatedUser me, @PathVariable long id) {
        return service.get(me.id(), id);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unsave(@AuthenticationPrincipal AuthenticatedUser me, @PathVariable long id) {
        service.unsave(me.id(), id);
    }
}
