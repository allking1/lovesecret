package com.project.lovesecret.common.error;

import static com.project.lovesecret.support.RealCsrf.csrf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.project.lovesecret.common.web.RequestIdFilter;
import com.project.lovesecret.support.IntegrationTest;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.RequestDispatcher;
import jakarta.validation.Path;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/** SPEC §2: every error is an HTTP status + {"code", "message"} (+ "fields" for validation). */
@IntegrationTest
class ErrorHandlingTest {

    @Autowired
    MockMvc mvc;

    @Test
    void businessException_returnsStatusCodeAndMessage() throws Exception {
        mvc.perform(get("/api/test/business-error").with(user("an")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.message").value(ErrorCode.NOT_FOUND.message()))
                .andExpect(jsonPath("$.fields").doesNotExist());
    }

    @Test
    void invalidBody_returnsValidationErrorWithFields() throws Exception {
        mvc.perform(post("/api/test/validate")
                        .with(user("an"))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"   \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.fields.name").value("Không được để trống."));
    }

    @Test
    void tooLongText_reportsConfiguredLimit() throws Exception {
        String name = "a".repeat(51); // limits.display-name = 50
        mvc.perform(post("/api/test/validate")
                        .with(user("an"))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"" + name + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.name").value("Tối đa 50 ký tự."));
    }

    @Test
    void methodValidation_reportsBodyFieldNamesNotParameterName() throws Exception {
        mvc.perform(post("/api/test/validate/1")
                        .with(user("an"))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.fields.name").value("Không được để trống."))
                .andExpect(jsonPath("$.fields.request").doesNotExist());
    }

    @Test
    void methodValidation_reportsInvalidPathVariable() throws Exception {
        mvc.perform(post("/api/test/validate/-1")
                        .with(user("an"))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"An\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.id").exists());
    }

    @Test
    void wrongHttpMethod_returns405Json() throws Exception {
        mvc.perform(get("/api/test/validate").with(user("an")))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"));
    }

    @Test
    void malformedJson_returnsValidationError() throws Exception {
        mvc.perform(post("/api/test/validate")
                        .with(user("an"))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{not json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    void unexpectedException_returns500WithoutLeakingDetails() throws Exception {
        mvc.perform(get("/api/test/unexpected-error").with(user("an")))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                .andExpect(jsonPath("$.message").value(ErrorCode.INTERNAL_ERROR.message()))
                .andExpect(content().string(not(containsString("secret internal detail"))));
    }

    /** The 5xx body carries the request id found in the log, and nothing else internal. */
    @Test
    void serverError_hasTraceIdMatchingRequestIdHeader() throws Exception {
        MvcResult result = mvc.perform(get("/api/test/unexpected-error").with(user("an")))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.traceId").isNotEmpty())
                .andReturn();
        String requestId = result.getResponse().getHeader(RequestIdFilter.HEADER);
        assertThat(requestId).isNotBlank();
        assertThat(result.getResponse().getContentAsString()).contains("\"traceId\":\"" + requestId + "\"");
    }

    @Test
    void clientError_hasRequestIdHeaderButNoTraceId() throws Exception {
        mvc.perform(get("/api/test/business-error").with(user("an")))
                .andExpect(header().exists(RequestIdFilter.HEADER))
                .andExpect(jsonPath("$.traceId").doesNotExist());
    }

    @Test
    void businessExceptionOnField_reportsTheField() throws Exception {
        mvc.perform(get("/api/test/field-error").with(user("an")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.fields.name").value(ErrorCode.VALIDATION_ERROR.message()));
    }

    /** A mapped UNIQUE violation becomes the module's business error, without naming the constraint. */
    @Test
    void mappedConstraintViolation_becomesBusinessErrorOnField() throws Exception {
        mvc.perform(get("/api/test/mapped-duplicate").with(user("an")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.fields.name").exists())
                .andExpect(content().string(not(containsString("uk_test_name"))));
    }

    @Test
    void unmappedUniqueViolation_returnsGenericConflict() throws Exception {
        mvc.perform(get("/api/test/unmapped-duplicate").with(user("an")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"))
                .andExpect(jsonPath("$.message").value(ErrorCode.CONFLICT.message()))
                .andExpect(content().string(not(containsString("uk_test_other"))));
    }

    /** CHECK / NOT NULL violations mean a bug in our code: 500, details only in the log. */
    @Test
    void checkViolation_returns500() throws Exception {
        mvc.perform(get("/api/test/check-violation").with(user("an")))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                .andExpect(content().string(not(containsString("ck_test_positive"))));
    }

    @Test
    void unknownApiPath_whenLoggedIn_returns404Json() throws Exception {
        mvc.perform(get("/api/does-not-exist").with(user("an")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    /**
     * An exception that escapes a security filter is forwarded by the container to /error, keeping the
     * original method. It must come back as ApiError 500 with the request's traceId, not as 401/403.
     */
    @Test
    void errorDispatchOfAWrite_returnsApiError500WithTraceId() throws Exception {
        mvc.perform(post("/error").with(errorDispatch(500, new IllegalStateException("db down at host x"))))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                .andExpect(jsonPath("$.traceId").value("trace-1"))
                .andExpect(content().string(not(containsString("db down"))));
    }

    @Test
    void errorDispatchOfAClientError_keepsTheStatus() throws Exception {
        mvc.perform(get("/error").with(errorDispatch(404, null)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.traceId").doesNotExist());
    }

    @Test
    void openingErrorDirectly_isNotFound() throws Exception {
        mvc.perform(get("/error"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    private static RequestPostProcessor errorDispatch(int status, Throwable failure) {
        return request -> {
            // What the container sets when it forwards a failed request to /error.
            request.setDispatcherType(DispatcherType.ERROR);
            request.setAttribute(RequestDispatcher.ERROR_REQUEST_URI, "/api/users/me");
            request.setAttribute(RequestDispatcher.ERROR_STATUS_CODE, status);
            request.setAttribute(RequestDispatcher.ERROR_EXCEPTION, failure);
            request.setAttribute(RequestIdFilter.ATTRIBUTE, "trace-1");
            return request;
        };
    }

    @Test
    void frameworkConflict_returnsConflictCode() throws Exception {
        mvc.perform(get("/api/test/conflict").with(user("an")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));
    }

    /** Framework 4xx without a dedicated code keep their real status. */
    @Test
    void otherClientError_keepsOriginalStatus() throws Exception {
        mvc.perform(get("/api/test/gone").with(user("an")))
                .andExpect(status().isGone())
                .andExpect(jsonPath("$.code").value("REQUEST_REJECTED"));
    }

    @Test
    void constraintNames_areComparedWithoutTablePrefixOrCase() {
        assertThat(DatabaseConstraints.normalizeName("users.UK_users_email")).isEqualTo("uk_users_email");
        assertThat(DatabaseConstraints.normalizeName("uk_users_email")).isEqualTo("uk_users_email");
        assertThat(DatabaseConstraints.normalizeName(null)).isNull();
    }

    /** Violation paths: "create.arg0.content" → "content"; a class-level rule ends unnamed. */
    @Test
    void lastNode_usesDeepestNamedNode_andNeverReturnsNull() {
        assertThat(GlobalExceptionHandler.lastNode(path("create", "arg0", "content")))
                .isEqualTo("content");
        assertThat(GlobalExceptionHandler.lastNode(path("create", "arg0", null)))
                .isEqualTo("arg0");
        assertThat(GlobalExceptionHandler.lastNode(path((String) null))).isEqualTo(GlobalExceptionHandler.WHOLE_OBJECT);
    }

    private static Path path(String... names) {
        List<Path.Node> nodes = Arrays.stream(names)
                .map(name -> {
                    Path.Node node = mock(Path.Node.class);
                    when(node.getName()).thenReturn(name);
                    return node;
                })
                .toList();
        Path path = mock(Path.class);
        when(path.iterator()).thenAnswer(invocation -> nodes.iterator());
        return path;
    }
}
