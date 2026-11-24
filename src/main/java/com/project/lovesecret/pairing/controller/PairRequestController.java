package com.project.lovesecret.pairing.controller;

import com.project.lovesecret.common.security.AuthenticatedUser;
import com.project.lovesecret.common.web.PageResponse;
import com.project.lovesecret.pairing.dto.CoupleResponse;
import com.project.lovesecret.pairing.dto.DeclineAllResponse;
import com.project.lovesecret.pairing.dto.PairRequestDirection;
import com.project.lovesecret.pairing.dto.PairRequestResponse;
import com.project.lovesecret.pairing.dto.SendPairRequestRequest;
import com.project.lovesecret.pairing.service.PairRequestService;
import jakarta.validation.Valid;
import java.net.URI;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Pair requests (SPEC 5.1). Accept, decline and cancel are state changes with their own rules, hence
 * custom actions; a cancelled request is kept as CANCELLED, so cancelling is not a {@code DELETE}.
 */
@RestController
@RequestMapping("/api/pair-requests")
public class PairRequestController {

    private final PairRequestService service;

    public PairRequestController(PairRequestService service) {
        this.service = service;
    }

    @PostMapping
    public ResponseEntity<PairRequestResponse> send(
            @AuthenticationPrincipal AuthenticatedUser me, @Valid @RequestBody SendPairRequestRequest body) {
        PairRequestResponse sent = service.send(me.id(), body.pairCode());
        return ResponseEntity.created(URI.create("/api/pair-requests/" + sent.id()))
                .body(sent);
    }

    /** {@code ?direction=incoming|outgoing}: live requests only, newest first (BR-PR-9). */
    @GetMapping
    public PageResponse<PairRequestResponse> list(
            @AuthenticationPrincipal AuthenticatedUser me,
            @RequestParam PairRequestDirection direction,
            @RequestParam(required = false) String cursor) {
        return service.list(me.id(), direction, cursor);
    }

    @GetMapping("/{id}")
    public PairRequestResponse get(@AuthenticationPrincipal AuthenticatedUser me, @PathVariable long id) {
        return service.get(me.id(), id);
    }

    @PostMapping("/{id}/accept")
    public CoupleResponse accept(@AuthenticationPrincipal AuthenticatedUser me, @PathVariable long id) {
        return service.accept(me.id(), id);
    }

    @PostMapping("/{id}/decline")
    public PairRequestResponse decline(@AuthenticationPrincipal AuthenticatedUser me, @PathVariable long id) {
        return service.decline(me.id(), id);
    }

    @PostMapping("/{id}/cancel")
    public PairRequestResponse cancel(@AuthenticationPrincipal AuthenticatedUser me, @PathVariable long id) {
        return service.cancel(me.id(), id);
    }

    @PostMapping("/decline-all")
    public DeclineAllResponse declineAll(@AuthenticationPrincipal AuthenticatedUser me) {
        return service.declineAll(me.id());
    }
}
