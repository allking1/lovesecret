package com.project.lovesecret.secret.controller;

import com.project.lovesecret.common.security.AuthenticatedUser;
import com.project.lovesecret.common.web.PageResponse;
import com.project.lovesecret.secret.dto.EditSecretRequest;
import com.project.lovesecret.secret.dto.OpenSecretRequest;
import com.project.lovesecret.secret.dto.OpenedSecretResponse;
import com.project.lovesecret.secret.dto.OwnSecretResponse;
import com.project.lovesecret.secret.dto.SecretAuthor;
import com.project.lovesecret.secret.dto.SecretPriceRequest;
import com.project.lovesecret.secret.dto.SecretResponse;
import com.project.lovesecret.secret.dto.WriteSecretRequest;
import com.project.lovesecret.secret.service.SecretService;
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
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Secrets (SPEC 5.6). The price is a sub-resource: {@code PUT} sets it (seal, or change), {@code DELETE} takes it
 * away (withdraw). Opening is a state change of its own ({@code POST …/open}). Without a couple:
 * {@code 403 NOT_IN_COUPLE}; any change while PAUSED: {@code 409 COUPLE_PAUSED} (BR-BR-2). Saving goes through
 * {@code POST /api/saved-items} with {@code sourceType SECRET}.
 */
@RestController
@RequestMapping("/api/secrets")
public class SecretController {

    private final SecretService service;

    public SecretController(SecretService service) {
        this.service = service;
    }

    @PostMapping
    public ResponseEntity<OwnSecretResponse> write(
            @AuthenticationPrincipal AuthenticatedUser me, @Valid @RequestBody WriteSecretRequest body) {
        OwnSecretResponse written = service.write(me.id(), body.title(), body.content());
        return ResponseEntity.created(URI.create("/api/secrets/" + written.id()))
                .body(written);
    }

    /** {@code ?author=me|partner} (me when left out). */
    @GetMapping
    public PageResponse<SecretResponse> list(
            @AuthenticationPrincipal AuthenticatedUser me,
            @RequestParam(defaultValue = "ME") SecretAuthor author,
            @RequestParam(required = false) String cursor) {
        return service.list(me.id(), author, cursor);
    }

    @GetMapping("/{id}")
    public SecretResponse get(@AuthenticationPrincipal AuthenticatedUser me, @PathVariable long id) {
        return service.get(me.id(), id);
    }

    @PatchMapping("/{id}")
    public OwnSecretResponse edit(
            @AuthenticationPrincipal AuthenticatedUser me,
            @PathVariable long id,
            @Valid @RequestBody EditSecretRequest body) {
        return service.edit(me.id(), id, body.title(), body.content());
    }

    /** Seal (BR-SC-2) or change the price (BR-SC-4). */
    @PutMapping("/{id}/price")
    public OwnSecretResponse setPrice(
            @AuthenticationPrincipal AuthenticatedUser me,
            @PathVariable long id,
            @Valid @RequestBody SecretPriceRequest body) {
        return service.setPrice(me.id(), id, body.price());
    }

    /** Withdraw: back to PRIVATE, the price is gone (BR-SC-5). */
    @DeleteMapping("/{id}/price")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void withdraw(@AuthenticationPrincipal AuthenticatedUser me, @PathVariable long id) {
        service.withdraw(me.id(), id);
    }

    /** BR-SC-6…8: {@code 409 SECRET_PRICE_CHANGED} or {@code 409 NOT_ENOUGH_STARS} when it cannot be opened. */
    @PostMapping("/{id}/open")
    public OpenedSecretResponse open(
            @AuthenticationPrincipal AuthenticatedUser me,
            @PathVariable long id,
            @Valid @RequestBody OpenSecretRequest body) {
        return service.open(me.id(), id, body.price());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal AuthenticatedUser me, @PathVariable long id) {
        service.delete(me.id(), id);
    }
}
