package com.project.lovesecret.auth.controller;

import com.project.lovesecret.auth.dto.LoginRequest;
import com.project.lovesecret.auth.dto.UserResponse;
import com.project.lovesecret.auth.security.BrowserSignIn;
import com.project.lovesecret.auth.service.AuthErrors;
import com.project.lovesecret.auth.service.LoginOutcome;
import com.project.lovesecret.auth.service.LoginService;
import com.project.lovesecret.common.error.BusinessException;
import com.project.lovesecret.common.error.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The session as a resource: {@code POST /api/sessions} signs in (SPEC BR-AC-1, BR-AC-5). Signing out
 * ({@code DELETE /api/sessions/current}) is Spring Security's logout filter, see {@code SecurityConfig}.
 */
@RestController
@RequestMapping("/api/sessions")
public class SessionController {

    private final LoginService loginService;
    private final BrowserSignIn browserSignIn;

    public SessionController(LoginService loginService, BrowserSignIn browserSignIn) {
        this.loginService = loginService;
        this.browserSignIn = browserSignIn;
    }

    @PostMapping
    public ResponseEntity<UserResponse> login(
            @Valid @RequestBody LoginRequest body, HttpServletRequest request, HttpServletResponse response) {
        return switch (loginService.attempt(body.email(), body.password())) {
            case LoginOutcome.Success success -> {
                browserSignIn.signIn(success.user(), body.remember(), request, response);
                // 201 without Location: a session is not a resource the API can read back.
                yield ResponseEntity.status(HttpStatus.CREATED)
                        .body(success.user().profile());
            }
            case LoginOutcome.BadCredentials bad -> throw new BusinessException(ErrorCode.BAD_CREDENTIALS);
            case LoginOutcome.Locked locked -> throw AuthErrors.loginLocked(locked.remaining());
        };
    }
}
