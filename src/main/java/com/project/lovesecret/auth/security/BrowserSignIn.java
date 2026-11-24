package com.project.lovesecret.auth.security;

import com.project.lovesecret.auth.service.SignedInUser;
import com.project.lovesecret.common.security.AuthenticatedUser;
import com.project.lovesecret.common.security.SessionAuthenticator;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;

/** What "signed in" means for a browser after registration or login: a session, maybe "remember me". */
@Component
public class BrowserSignIn {

    private final SessionAuthenticator sessions;
    private final RememberMeLoginServices rememberMe;

    public BrowserSignIn(SessionAuthenticator sessions, RememberMeLoginServices rememberMe) {
        this.sessions = sessions;
        this.rememberMe = rememberMe;
    }

    /**
     * The browser's previous remember-me login is always forgotten first: it may belong to another
     * account, which would otherwise come back once this session expires.
     */
    public void signIn(SignedInUser user, boolean remember, HttpServletRequest request, HttpServletResponse response) {
        rememberMe.forgetThisBrowser(request, response);
        sessions.signIn(new AuthenticatedUser(user.id(), user.credentialsVersion()), request, response);
        if (remember) {
            rememberMe.remember(user.id(), user.credentialsVersion(), request, response);
        }
    }

    /** After a password change: same browser, new credentials version, new session id. */
    public void refresh(long userId, int credentialsVersion, HttpServletRequest request, HttpServletResponse response) {
        sessions.signIn(new AuthenticatedUser(userId, credentialsVersion), request, response);
    }
}
