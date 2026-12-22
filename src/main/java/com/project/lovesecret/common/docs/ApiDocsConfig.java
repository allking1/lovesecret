package com.project.lovesecret.common.docs;

import com.project.lovesecret.common.security.SecurityConfig;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import java.util.List;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springdoc.core.customizers.OperationCustomizer;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.util.ClassUtils;

/**
 * Swagger UI and the OpenAPI document (SPEC §2), for trying the API by hand. Exists only where
 * {@code springdoc.api-docs.enabled=true}, i.e. in the {@code dev} profile.
 *
 * <p>The documentation has a filter chain of its own instead of more public paths in
 * {@link SecurityConfig}: when this class is not loaded the chain is gone too, and the "deny by default"
 * rule covers those paths again. The endpoints it describes stay behind the main chain.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "springdoc.api-docs.enabled", havingValue = "true")
class ApiDocsConfig {

    private static final String[] DOCS_PATHS = {"/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs/**"};

    private static final String AUTH_TAG = "auth";

    /**
     * Read-only and public. It shares the CSRF token repository with the main chain, so opening the page
     * already sets the cookie that the first "Try it out" (register or login) has to send back.
     */
    @Bean
    @Order(0) // before the main chain, which matches every request
    SecurityFilterChain apiDocsFilterChain(HttpSecurity http, CsrfTokenRepository csrfTokenRepository)
            throws Exception {
        http.securityMatcher(DOCS_PATHS)
                .authorizeHttpRequests(auth -> auth.requestMatchers(HttpMethod.GET)
                        .permitAll()
                        .anyRequest()
                        .denyAll())
                .csrf(csrf -> csrf.spa().csrfTokenRepository(csrfTokenRepository))
                .requestCache(cache -> cache.disable())
                .headers(headers -> headers.contentSecurityPolicy(
                        csp -> csp.policyDirectives(SecurityConfig.CONTENT_SECURITY_POLICY)));
        return http.build();
    }

    @Bean
    OpenAPI apiDescription() {
        return new OpenAPI().info(new Info().title("LoveSecret API").version("1.0"));
    }

    /** Groups endpoints by module ({@code diary}, {@code secret}…) instead of by controller class. */
    @Bean
    OperationCustomizer tagByModule() {
        return (operation, handler) -> {
            // Controllers live in <base>.<module>.controller (checked by ArchitectureTest).
            String modulePackage =
                    ClassUtils.getPackageName(handler.getBeanType().getPackageName());
            return operation.tags(List.of(ClassUtils.getShortName(modulePackage)));
        };
    }

    /** Logout is Spring Security's filter, not a controller, so springdoc cannot find it by itself. */
    @Bean
    OpenApiCustomizer documentLogout() {
        Operation logout = new Operation()
                .addTagsItem(AUTH_TAG)
                .operationId("logout")
                .responses(new ApiResponses()
                        .addApiResponse(
                                String.valueOf(HttpStatus.NO_CONTENT.value()),
                                new ApiResponse().description(HttpStatus.NO_CONTENT.getReasonPhrase())));
        return openApi -> openApi.getPaths().addPathItem(SecurityConfig.LOGOUT_PATH, new PathItem().delete(logout));
    }
}
