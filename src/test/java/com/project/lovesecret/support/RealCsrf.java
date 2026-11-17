package com.project.lovesecret.support;

import com.project.lovesecret.common.security.SecurityConfig;
import jakarta.servlet.http.Cookie;
import java.util.Arrays;
import java.util.UUID;
import java.util.stream.Stream;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * Sends a valid CSRF token the way the browser does: the same value in the CSRF cookie and the
 * {@code X-XSRF-TOKEN} header, checked by the real security configuration.
 *
 * <p><b>Use this instead of Spring Security's {@code SecurityMockMvcRequestPostProcessors.csrf()}.</b>
 * That helper permanently swaps the CSRF token repository inside the shared (cached) filter chain,
 * after which the server no longer writes the CSRF cookie in any later test.
 */
public final class RealCsrf {

    public static final String COOKIE = SecurityConfig.CSRF_COOKIE;
    public static final String HEADER = SecurityConfig.CSRF_HEADER;

    private RealCsrf() {}

    public static RequestPostProcessor csrf() {
        return request -> {
            String token = UUID.randomUUID().toString();
            // Replace any CSRF cookie the request already carries: the server reads the first one.
            Cookie[] existing = request.getCookies() == null ? new Cookie[0] : request.getCookies();
            Cookie[] cookies = Stream.concat(
                            Arrays.stream(existing).filter(c -> !COOKIE.equals(c.getName())),
                            Stream.of(new Cookie(COOKIE, token)))
                    .toArray(Cookie[]::new);
            request.setCookies(cookies);
            request.addHeader(HEADER, token);
            return request;
        };
    }
}
