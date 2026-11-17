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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.project.lovesecret.support.IntegrationTest;
import jakarta.validation.Path;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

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
        mvc.perform(post("/api/test/validate").with(user("an")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"   \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.fields.name").value("Không được để trống."));
    }

    @Test
    void tooLongText_reportsConfiguredLimit() throws Exception {
        String name = "a".repeat(51); // limits.display-name = 50
        mvc.perform(post("/api/test/validate").with(user("an")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"" + name + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.name").value("Tối đa 50 ký tự."));
    }

    @Test
    void methodValidation_reportsBodyFieldNamesNotParameterName() throws Exception {
        mvc.perform(post("/api/test/validate/1").with(user("an")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.fields.name").value("Không được để trống."))
                .andExpect(jsonPath("$.fields.request").doesNotExist());
    }

    @Test
    void methodValidation_reportsInvalidPathVariable() throws Exception {
        mvc.perform(post("/api/test/validate/-1").with(user("an")).with(csrf())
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
        mvc.perform(post("/api/test/validate").with(user("an")).with(csrf())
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
                .andExpect(jsonPath("$.message").value(not(containsString("secret internal detail"))));
    }

    @Test
    void unknownApiPath_whenLoggedIn_returns404Json() throws Exception {
        mvc.perform(get("/api/does-not-exist").with(user("an")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    /** Framework 4xx other than 400/401/403/404/405/415 keep their real status. */
    @Test
    void otherClientError_keepsOriginalStatus() throws Exception {
        mvc.perform(get("/api/test/conflict").with(user("an")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("REQUEST_REJECTED"));
    }

    /** Violation paths: "create.arg0.content" → "content"; a class-level rule ends unnamed. */
    @Test
    void lastNode_usesDeepestNamedNode_andNeverReturnsNull() {
        assertThat(GlobalExceptionHandler.lastNode(path("create", "arg0", "content"))).isEqualTo("content");
        assertThat(GlobalExceptionHandler.lastNode(path("create", "arg0", null))).isEqualTo("arg0");
        assertThat(GlobalExceptionHandler.lastNode(path((String) null)))
                .isEqualTo(GlobalExceptionHandler.WHOLE_OBJECT);
    }

    private static Path path(String... names) {
        List<Path.Node> nodes = Arrays.stream(names).map(name -> {
            Path.Node node = mock(Path.Node.class);
            when(node.getName()).thenReturn(name);
            return node;
        }).toList();
        Path path = mock(Path.class);
        when(path.iterator()).thenAnswer(invocation -> nodes.iterator());
        return path;
    }
}
