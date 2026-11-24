package com.project.lovesecret.auth.dto;

import com.project.lovesecret.auth.entity.User;

/** The caller's own account. Only ever returned to its owner: it contains the e-mail (BR-PR-14). */
public record UserResponse(String email, String displayName) {

    public static UserResponse from(User user) {
        return new UserResponse(user.getEmail(), user.getDisplayName());
    }
}
