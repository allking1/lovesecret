package com.project.lovesecret.auth.security;

import com.project.lovesecret.auth.service.AccountService;
import com.project.lovesecret.common.security.AuthenticatedUser;
import com.project.lovesecret.common.security.SessionValidator;
import org.springframework.stereotype.Component;

/**
 * A session stays valid while its credentials version equals the user's current one; a password
 * change bumps it (SPEC BR-AC-4). One primary-key read per authenticated request.
 */
@Component
public class CredentialsVersionValidator implements SessionValidator {

    private final AccountService accounts;

    public CredentialsVersionValidator(AccountService accounts) {
        this.accounts = accounts;
    }

    @Override
    public boolean isStillValid(AuthenticatedUser user) {
        return accounts.isCurrentVersion(user.id(), user.credentialsVersion());
    }
}
