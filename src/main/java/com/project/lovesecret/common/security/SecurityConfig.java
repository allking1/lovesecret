package com.project.lovesecret.common.security;

import com.project.lovesecret.common.error.ErrorCode;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfException;

/**
 * Session-cookie authentication with CSRF protection (SPEC §2).
 *
 * <ul>
 *   <li><b>Deny by default.</b> Static frontend files are public, every {@code /api/**} call needs
 *       login, and anything else is refused. Public endpoints such as register/login are listed
 *       one by one when they are added (slice 2), never with a wildcard, so a new endpoint is
 *       protected unless someone opens it on purpose.
 *   <li><b>CSRF</b> is Spring Security's own token check, in SPA mode because the pages are static
 *       files (there is no server-rendered form to put a hidden {@code _csrf} field in). Spring
 *       sends the token with every response in the {@value #CSRF_COOKIE} cookie (readable by JS);
 *       {@code js/api.js} sends it back in the {@value #CSRF_HEADER} header on every
 *       POST/PUT/PATCH/DELETE. Another site cannot read our cookie, so it cannot forge the header.
 *   <li>No form login, HTTP Basic or redirects: the API answers 401/403 with the SPEC §2 JSON body.
 * </ul>
 */
@Configuration(proxyBeanMethods = false)
public class SecurityConfig {

    /** Named after the app so other apps on another localhost port do not overwrite it. */
    public static final String CSRF_COOKIE = "LOVESECRET_XSRF";

    public static final String CSRF_HEADER = "X-XSRF-TOKEN";

    /** Static files of the frontend (see src/main/resources/static). */
    private static final String[] STATIC_RESOURCES = {
        "/", "/*.html", "/css/**", "/js/**", "/fonts/**", "/img/**", "/favicon.ico", "/error"
    };

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, ApiErrorWriter errorWriter) throws Exception {
        http.authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.GET, STATIC_RESOURCES).permitAll()
                        .requestMatchers("/api/**").authenticated()
                        .anyRequest().denyAll())
                .csrf(csrf -> csrf.spa().csrfTokenRepository(csrfTokenRepository()))
                // The app never redirects after login, so remembering the request that hit 401
                // is useless; disabling it also stops anonymous requests from creating sessions.
                .requestCache(cache -> cache.disable())
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable) // the logout endpoint comes with slice 2
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint((request, response, e) ->
                                errorWriter.write(response, ErrorCode.UNAUTHENTICATED))
                        .accessDeniedHandler((request, response, e) -> errorWriter.write(
                                response, e instanceof CsrfException ? ErrorCode.CSRF_INVALID : ErrorCode.FORBIDDEN)));
        return http.build();
    }

    private static CookieCsrfTokenRepository csrfTokenRepository() {
        CookieCsrfTokenRepository repository = CookieCsrfTokenRepository.withHttpOnlyFalse();
        repository.setCookieName(CSRF_COOKIE);
        repository.setHeaderName(CSRF_HEADER);
        return repository;
    }
}
