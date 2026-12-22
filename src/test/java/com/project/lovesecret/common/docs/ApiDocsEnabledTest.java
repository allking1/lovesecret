package com.project.lovesecret.common.docs;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.jayway.jsonpath.JsonPath;
import com.project.lovesecret.LovesecretApplication;
import com.project.lovesecret.common.controller.ApiErrorController;
import com.project.lovesecret.common.security.ApiErrorWriter;
import com.project.lovesecret.common.security.PersistentLoginServices;
import com.project.lovesecret.common.security.SecurityConfig;
import com.project.lovesecret.common.security.SessionValidator;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.boot.mail.autoconfigure.MailSenderAutoConfiguration;
import org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.util.ClassUtils;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/**
 * SPEC §2: what the {@code dev} profile publishes about the API.
 *
 * <p>A small web context instead of {@code @IntegrationTest}: the documentation is switched on by a property, and
 * the shared test context has it off. The document is built from the signatures of the controllers, which are mocks
 * here because no endpoint is called, so there is no second database to start.
 */
class ApiDocsEnabledTest {

    private static final String OPENAPI = "/v3/api-docs";
    private static final String LOGOUT = "DELETE " + SecurityConfig.LOGOUT_PATH;

    @Configuration(proxyBeanMethods = false)
    @EnableAutoConfiguration(
            exclude = {
                DataSourceAutoConfiguration.class,
                MailSenderAutoConfiguration.class,
                UserDetailsServiceAutoConfiguration.class
            })
    static class WebOnly {}

    @FunctionalInterface
    private interface Check {
        void run(WebApplicationContext context, MockMvc mvc) throws Exception;
    }

    @Test
    void openApiDocument_listsExactlyTheEndpointsOfTheApplication() {
        withDocs((context, mvc) -> {
            List<String> expected = new ArrayList<>(controllerEndpoints(context));
            expected.add(LOGOUT);

            assertThat(documentedEndpoints(openApi(mvc))).containsExactlyInAnyOrderElementsOf(expected);
        });
    }

    @Test
    void endpoints_areGroupedByModule() {
        withDocs((context, mvc) -> {
            String document = openApi(mvc);

            assertThat(tags(document, "/api/secrets/{id}/open", "post")).containsExactly("secret");
            assertThat(tags(document, "/api/couples/current/breakup", "post")).containsExactly("breakup");
            assertThat(tags(document, SecurityConfig.LOGOUT_PATH, "delete")).containsExactly("auth");
        });
    }

    /** The signed-in user comes from the session; nobody types it into a form. */
    @Test
    void signedInUser_isNotAParameter() {
        withDocs((context, mvc) -> {
            List<String> names = JsonPath.read(openApi(mvc), "$.paths..parameters[*].name");

            assertThat(names).contains("id", "cursor").doesNotContain("me");
        });
    }

    /** "Try it out" would answer 403 CSRF_INVALID if these names differed from the ones the server checks. */
    @Test
    void swaggerUi_sendsTheCsrfHeaderOfThisApplication() {
        withDocs((context, mvc) -> {
            String script = body(mvc, get("/swagger-ui/swagger-initializer.js"));

            assertThat(script).contains("; " + SecurityConfig.CSRF_COOKIE + "=");
            assertThat(script).contains("['" + SecurityConfig.CSRF_HEADER + "']");
        });
    }

    @Test
    void openingTheDocs_setsTheCsrfCookieAndKeepsTheContentSecurityPolicy() {
        withDocs((context, mvc) -> {
            MockHttpServletResponse page = response(mvc, get("/swagger-ui/index.html"));

            assertThat(page.getStatus()).isEqualTo(HttpStatus.OK.value());
            assertThat(page.getCookie(SecurityConfig.CSRF_COOKIE)).isNotNull();
            assertThat(page.getHeader("Content-Security-Policy")).isEqualTo(SecurityConfig.CONTENT_SECURITY_POLICY);
        });
    }

    /** The docs open their own paths only; the API behind them still needs a login. */
    @Test
    void api_isStillProtected() {
        withDocs((context, mvc) -> {
            assertThat(response(mvc, get("/api/users/me")).getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED.value());
            assertThat(response(mvc, get("/admin/export")).getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED.value());
            assertThat(response(mvc, post("/api/users")).getStatus()).isEqualTo(HttpStatus.FORBIDDEN.value());
        });
    }

    // ---------------------------------------------------------------- helpers

    private static void withDocs(Check check) {
        runner().run(context -> {
            assertThat(context).hasNotFailed();
            check.run(
                    context,
                    MockMvcBuilders.webAppContextSetup(context)
                            .apply(springSecurity())
                            .build());
        });
    }

    /** The real {@code application-dev.yml}; profile {@code test} next to it keeps the developer's .env out. */
    private static WebApplicationContextRunner runner() {
        WebApplicationContextRunner runner = new WebApplicationContextRunner()
                .withPropertyValues("spring.profiles.active=dev,test")
                .withInitializer(new ConfigDataApplicationContextInitializer())
                .withUserConfiguration(WebOnly.class, SecurityConfig.class, ApiDocsConfig.class)
                .withBean(ApiErrorWriter.class)
                .withBean(SessionValidator.class, () -> mock(SessionValidator.class))
                .withBean(PersistentLoginServices.class, () -> mock(PersistentLoginServices.class));
        for (Class<?> controller : controllers()) {
            runner = withMock(runner, controller);
        }
        return runner;
    }

    private static <T> WebApplicationContextRunner withMock(WebApplicationContextRunner runner, Class<T> type) {
        return runner.withBean(type, () -> mock(type));
    }

    /** Every controller of the application, found the way Spring finds them; test controllers live elsewhere. */
    private static List<Class<?>> controllers() {
        var scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(RestController.class));
        List<Class<?>> found = new ArrayList<>();
        for (var candidate : scanner.findCandidateComponents(LovesecretApplication.class.getPackageName())) {
            Class<?> type = ClassUtils.resolveClassName(candidate.getBeanClassName(), null);
            if (type.getPackageName().endsWith(".controller")) {
                found.add(type);
            }
        }
        return found;
    }

    /** {@code "GET /api/users/me"} for every mapping Spring MVC really serves, except the error page. */
    private static List<String> controllerEndpoints(WebApplicationContext context) {
        List<String> endpoints = new ArrayList<>();
        context.getBean("requestMappingHandlerMapping", RequestMappingHandlerMapping.class)
                .getHandlerMethods()
                .forEach((mapping, handler) -> {
                    boolean ours = handler.getBeanType().getPackageName().endsWith(".controller")
                            && handler.getBeanType() != ApiErrorController.class;
                    if (ours) {
                        mapping.getMethodsCondition()
                                .getMethods()
                                .forEach(method -> mapping.getPatternValues()
                                        .forEach(path -> endpoints.add(method.name() + " " + path)));
                    }
                });
        assertThat(endpoints).isNotEmpty();
        return endpoints;
    }

    private static List<String> documentedEndpoints(String document) {
        Map<String, Map<String, Object>> paths = JsonPath.read(document, "$.paths");
        List<String> endpoints = new ArrayList<>();
        paths.forEach((path, methods) ->
                methods.keySet().forEach(method -> endpoints.add(method.toUpperCase() + " " + path)));
        return endpoints;
    }

    private static List<String> tags(String document, String path, String method) {
        return JsonPath.read(document, "$.paths['" + path + "']." + method + ".tags");
    }

    private static String openApi(MockMvc mvc) throws Exception {
        return body(mvc, get(OPENAPI));
    }

    private static String body(MockMvc mvc, MockHttpServletRequestBuilder request) throws Exception {
        MockHttpServletResponse response = response(mvc, request);
        assertThat(response.getStatus()).isEqualTo(HttpStatus.OK.value());
        return response.getContentAsString();
    }

    private static MockHttpServletResponse response(MockMvc mvc, MockHttpServletRequestBuilder request)
            throws Exception {
        return mvc.perform(request).andReturn().getResponse();
    }
}
