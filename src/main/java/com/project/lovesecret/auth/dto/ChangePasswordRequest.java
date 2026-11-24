package com.project.lovesecret.auth.dto;

import com.project.lovesecret.common.validation.PasswordText;
import jakarta.validation.constraints.NotEmpty;

/** {@code PUT /api/users/me/password} (BR-AC-4). */
public record ChangePasswordRequest(
        @NotEmpty(message = "Không được để trống.") String currentPassword,
        @PasswordText String newPassword) {}
