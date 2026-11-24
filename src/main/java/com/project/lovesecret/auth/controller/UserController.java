package com.project.lovesecret.auth.controller;

import com.project.lovesecret.auth.dto.ChangePasswordRequest;
import com.project.lovesecret.auth.dto.PairCodeResponse;
import com.project.lovesecret.auth.dto.RegisterRequest;
import com.project.lovesecret.auth.dto.UpdateUserRequest;
import com.project.lovesecret.auth.dto.UserResponse;
import com.project.lovesecret.auth.security.BrowserSignIn;
import com.project.lovesecret.auth.security.RememberMeLoginServices;
import com.project.lovesecret.auth.service.AccountService;
import com.project.lovesecret.auth.service.AuthErrors;
import com.project.lovesecret.auth.service.PairCodeService;
import com.project.lovesecret.auth.service.PasswordChangeOutcome;
import com.project.lovesecret.auth.service.RegistrationService;
import com.project.lovesecret.auth.service.SignedInUser;
import com.project.lovesecret.common.error.BusinessException;
import com.project.lovesecret.common.error.ErrorCode;
import com.project.lovesecret.common.security.AuthenticatedUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.net.URI;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Accounts: {@code POST /api/users} registers, {@code /api/users/me} is the caller's own (SPEC 5.1). */
@RestController
@RequestMapping("/api/users")
public class UserController {

    private static final URI ME = URI.create("/api/users/me");
    private static final URI PAIR_CODE = URI.create("/api/users/me/pair-code");

    private final RegistrationService registrationService;
    private final AccountService accountService;
    private final PairCodeService pairCodeService;
    private final BrowserSignIn browserSignIn;
    private final RememberMeLoginServices rememberMe;

    public UserController(
            RegistrationService registrationService,
            AccountService accountService,
            PairCodeService pairCodeService,
            BrowserSignIn browserSignIn,
            RememberMeLoginServices rememberMe) {
        this.registrationService = registrationService;
        this.accountService = accountService;
        this.pairCodeService = pairCodeService;
        this.browserSignIn = browserSignIn;
        this.rememberMe = rememberMe;
    }

    /** BR-AC-1: create the account and sign in at once. */
    @PostMapping
    public ResponseEntity<UserResponse> register(
            @Valid @RequestBody RegisterRequest body, HttpServletRequest request, HttpServletResponse response) {
        SignedInUser user = registrationService.register(body.email(), body.password(), body.displayName());
        browserSignIn.signIn(user, body.remember(), request, response);
        return ResponseEntity.created(ME).body(user.profile());
    }

    @GetMapping("/me")
    public UserResponse me(@AuthenticationPrincipal AuthenticatedUser me) {
        return accountService.get(me.id());
    }

    @PatchMapping("/me")
    public UserResponse update(
            @AuthenticationPrincipal AuthenticatedUser me, @Valid @RequestBody UpdateUserRequest body) {
        return accountService.updateProfile(me.id(), body.displayName(), body.acceptPairRequests());
    }

    /** BR-PC-1: the caller's code and how many changes are left today. */
    @GetMapping("/me/pair-code")
    public PairCodeResponse pairCode(@AuthenticationPrincipal AuthenticatedUser me) {
        return pairCodeService.current(me.id());
    }

    /** BR-PC-2/3: a new code replaces the old one (not idempotent, hence POST, not PUT). */
    @PostMapping("/me/pair-code")
    public ResponseEntity<PairCodeResponse> regeneratePairCode(@AuthenticationPrincipal AuthenticatedUser me) {
        return ResponseEntity.created(PAIR_CODE).body(pairCodeService.regenerate(me.id()));
    }

    /** BR-AC-4: this browser stays signed in; every other session and remember-me browser ends. */
    @PutMapping("/me/password")
    public ResponseEntity<Void> changePassword(
            @AuthenticationPrincipal AuthenticatedUser me,
            @Valid @RequestBody ChangePasswordRequest body,
            HttpServletRequest request,
            HttpServletResponse response) {
        String keepSeries = rememberMe.currentSeries(request).orElse(null);
        return switch (accountService.changePassword(me.id(), body.currentPassword(), body.newPassword(), keepSeries)) {
            case PasswordChangeOutcome.Changed changed -> {
                browserSignIn.refresh(me.id(), changed.credentialsVersion(), request, response);
                yield ResponseEntity.noContent().build();
            }
            case PasswordChangeOutcome.WrongCurrentPassword wrong ->
                throw BusinessException.onField(ErrorCode.CURRENT_PASSWORD_INCORRECT, "currentPassword");
            case PasswordChangeOutcome.Locked locked -> throw AuthErrors.loginLocked(locked.remaining());
        };
    }
}
