package com.project.lovesecret.star.controller;

import com.project.lovesecret.common.security.AuthenticatedUser;
import com.project.lovesecret.common.web.PageResponse;
import com.project.lovesecret.star.dto.GiveStarsRequest;
import com.project.lovesecret.star.dto.StarGiftDirection;
import com.project.lovesecret.star.dto.StarGiftResponse;
import com.project.lovesecret.star.dto.StarWalletResponse;
import com.project.lovesecret.star.service.StarGiftService;
import jakarta.validation.Valid;
import java.net.URI;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Star gifting (SPEC 5.5). Gifts are never changed or taken back (BR-SG-4), so there is no PATCH or DELETE.
 * Without a couple: {@code 403 NOT_IN_COUPLE}; giving while PAUSED: {@code 409 COUPLE_PAUSED}.
 */
@RestController
public class StarController {

    private final StarGiftService service;

    public StarController(StarGiftService service) {
        this.service = service;
    }

    /** BR-SG-7: the caller's own wallet only. */
    @GetMapping("/api/star-wallets/me")
    public StarWalletResponse wallet(@AuthenticationPrincipal AuthenticatedUser me) {
        return service.wallet(me.id());
    }

    /** {@code ?direction=received|given} (received when left out): newest first (BR-SG-5, BR-SG-7). */
    @GetMapping("/api/star-gifts")
    public PageResponse<StarGiftResponse> list(
            @AuthenticationPrincipal AuthenticatedUser me,
            @RequestParam(defaultValue = "RECEIVED") StarGiftDirection direction,
            @RequestParam(required = false) String cursor) {
        return service.list(me.id(), direction, cursor);
    }

    @GetMapping("/api/star-gifts/{id}")
    public StarGiftResponse get(@AuthenticationPrincipal AuthenticatedUser me, @PathVariable long id) {
        return service.get(me.id(), id);
    }

    /** BR-SG-1, BR-SG-2: {@code 429 STAR_DAILY_LIMIT} when the stars would pass today's limit. */
    @PostMapping("/api/star-gifts")
    public ResponseEntity<StarGiftResponse> give(
            @AuthenticationPrincipal AuthenticatedUser me, @Valid @RequestBody GiveStarsRequest body) {
        StarGiftResponse created = service.give(me.id(), body);
        return ResponseEntity.created(URI.create("/api/star-gifts/" + created.id()))
                .body(created);
    }
}
