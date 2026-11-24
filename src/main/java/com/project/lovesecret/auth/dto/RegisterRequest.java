package com.project.lovesecret.auth.dto;

import com.project.lovesecret.common.validation.BoundedText;
import com.project.lovesecret.common.validation.EmailAddress;
import com.project.lovesecret.common.validation.PasswordText;
import com.project.lovesecret.common.validation.TextLimit;

/**
 * {@code POST /api/users} (BR-AC-1, BR-AC-3).
 *
 * @param rememberMe keep this browser signed in (BR-AC-6); on unless sent as {@code false}
 */
public record RegisterRequest(
        @EmailAddress String email,
        @PasswordText String password,
        @BoundedText(TextLimit.DISPLAY_NAME) String displayName,
        Boolean rememberMe) {

    /** BR-AC-6: "remember me" is on by default. */
    public boolean remember() {
        return !Boolean.FALSE.equals(rememberMe);
    }
}
