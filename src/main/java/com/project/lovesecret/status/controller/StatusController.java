package com.project.lovesecret.status.controller;

import com.project.lovesecret.common.security.AuthenticatedUser;
import com.project.lovesecret.status.dto.SetStatusRequest;
import com.project.lovesecret.status.dto.StatusBoardResponse;
import com.project.lovesecret.status.dto.StatusResponse;
import com.project.lovesecret.status.service.StatusService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Status (SPEC 5.4). Without a couple: {@code 403 NOT_IN_COUPLE}; writes while PAUSED: {@code 409}. */
@RestController
@RequestMapping("/api/statuses")
public class StatusController {

    private final StatusService service;

    public StatusController(StatusService service) {
        this.service = service;
    }

    @GetMapping
    public StatusBoardResponse board(@AuthenticationPrincipal AuthenticatedUser me) {
        return service.board(me.id());
    }

    @PutMapping("/me")
    public StatusResponse set(
            @AuthenticationPrincipal AuthenticatedUser me, @Valid @RequestBody SetStatusRequest request) {
        return service.set(me.id(), request.content());
    }

    @DeleteMapping("/me")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void clear(@AuthenticationPrincipal AuthenticatedUser me) {
        service.clear(me.id());
    }
}
