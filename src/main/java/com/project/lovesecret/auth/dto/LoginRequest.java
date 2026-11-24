package com.project.lovesecret.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;

/**
 * {@code POST /api/sessions}. Only "present" is validated: a badly formed e-mail or password simply
 * matches no account, and answering "wrong format" would tell more than BR-AC-5 allows.
 *
 * @param rememberMe keep this browser signed in (BR-AC-6); on unless sent as {@code false}
 */
public record LoginRequest(
        @NotBlank(message = "Không được để trống.") String email,
        @NotEmpty(message = "Không được để trống.") String password,
        Boolean rememberMe) {

    /** BR-AC-6: "remember me" is on by default. */
    public boolean remember() {
        return !Boolean.FALSE.equals(rememberMe);
    }
}
