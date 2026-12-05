package com.project.lovesecret.event.controller;

import com.project.lovesecret.common.security.AuthenticatedUser;
import com.project.lovesecret.common.web.PageResponse;
import com.project.lovesecret.event.dto.CreateEventRequest;
import com.project.lovesecret.event.dto.EventResponse;
import com.project.lovesecret.event.dto.UpdateEventRequest;
import com.project.lovesecret.event.service.EventService;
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
 * The caller's own events (SPEC 5.2). The partner's events are a 404 on every endpoint (BR-EV-1). Without a
 * couple: {@code 403 NOT_IN_COUPLE}; writes while PAUSED: {@code 409 COUPLE_PAUSED}.
 */
@RestController
@RequestMapping("/api/events")
public class EventController {

    private final EventService service;

    public EventController(EventService service) {
        this.service = service;
    }

    /** Nearest milestone first (BR-EV-10). */
    @GetMapping
    public PageResponse<EventResponse> list(
            @AuthenticationPrincipal AuthenticatedUser me, @RequestParam(required = false) String cursor) {
        return service.list(me.id(), cursor);
    }

    @GetMapping("/{id}")
    public EventResponse get(@AuthenticationPrincipal AuthenticatedUser me, @PathVariable long id) {
        return service.get(me.id(), id);
    }

    @PostMapping
    public ResponseEntity<EventResponse> create(
            @AuthenticationPrincipal AuthenticatedUser me, @Valid @RequestBody CreateEventRequest body) {
        EventResponse created = service.create(me.id(), body);
        return ResponseEntity.created(URI.create("/api/events/" + created.id())).body(created);
    }

    @PatchMapping("/{id}")
    public EventResponse update(
            @AuthenticationPrincipal AuthenticatedUser me,
            @PathVariable long id,
            @Valid @RequestBody UpdateEventRequest body) {
        return service.update(me.id(), id, body);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal AuthenticatedUser me, @PathVariable long id) {
        service.delete(me.id(), id);
    }
}
