package com.project.lovesecret.notification.controller;

import com.project.lovesecret.common.security.AuthenticatedUser;
import com.project.lovesecret.common.web.PageResponse;
import com.project.lovesecret.notification.dto.NotificationResponse;
import com.project.lovesecret.notification.dto.ReadAllRequest;
import com.project.lovesecret.notification.dto.ReadAllResponse;
import com.project.lovesecret.notification.dto.UnreadCountResponse;
import com.project.lovesecret.notification.service.NotificationService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * The caller's notifications (SPEC 5.8). Needs no couple (SPEC §5). Notifications are created by the server only,
 * so there is no POST that creates one; marking as read is a custom action.
 */
@RestController
@RequestMapping("/api/notifications")
public class NotificationController {

    private final NotificationService service;

    public NotificationController(NotificationService service) {
        this.service = service;
    }

    /** BR-NT-5: newest first, cursor-paged. */
    @GetMapping
    public PageResponse<NotificationResponse> list(
            @AuthenticationPrincipal AuthenticatedUser me, @RequestParam(required = false) String cursor) {
        return service.list(me.id(), cursor);
    }

    /** BR-NT-5: asked every {@code pollIntervalMs} by every page. */
    @GetMapping("/unread-count")
    public UnreadCountResponse unreadCount(@AuthenticationPrincipal AuthenticatedUser me) {
        return service.unreadCount(me.id());
    }

    /** BR-NT-5: idempotent; someone else's notification is {@code 404} like a missing one. */
    @PostMapping("/{id}/read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void markRead(@AuthenticationPrincipal AuthenticatedUser me, @PathVariable long id) {
        service.markRead(me.id(), id);
    }

    /** BR-NT-5: every unread notification up to {@code upToId}. */
    @PostMapping("/read-all")
    public ReadAllResponse markAllRead(
            @AuthenticationPrincipal AuthenticatedUser me, @Valid @RequestBody ReadAllRequest body) {
        return service.markAllRead(me.id(), body.upToId());
    }
}
