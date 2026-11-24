package com.project.lovesecret.auth.service;

import com.project.lovesecret.auth.dto.UserResponse;
import com.project.lovesecret.auth.entity.User;

/** Result of a successful registration or login: what the session needs and what the client sees. */
public record SignedInUser(long id, int credentialsVersion, UserResponse profile) {

    static SignedInUser of(User user) {
        return new SignedInUser(user.getId(), user.getCredentialsVersion(), UserResponse.from(user));
    }
}
