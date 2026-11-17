package com.project.lovesecret.support;

import com.project.lovesecret.common.error.BusinessException;
import com.project.lovesecret.common.error.ErrorCode;
import com.project.lovesecret.common.validation.BoundedText;
import com.project.lovesecret.common.validation.TextLimit;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** Test-only endpoints that trigger each kind of error, to check the SPEC §2 error format. */
@RestController
class TestErrorController {

    @GetMapping("/api/test/business-error")
    void businessError() {
        throw new BusinessException(ErrorCode.NOT_FOUND);
    }

    @GetMapping("/api/test/conflict")
    void conflict() {
        throw new ResponseStatusException(HttpStatus.CONFLICT);
    }

    @GetMapping("/api/test/unexpected-error")
    void unexpectedError() {
        throw new IllegalStateException("secret internal detail");
    }

    @PostMapping("/api/test/validate")
    NameRequest validate(@Valid @RequestBody NameRequest request) {
        return request;
    }

    /** A constrained path variable switches Spring to method validation for the whole call. */
    @PostMapping("/api/test/validate/{id}")
    NameRequest validateWithId(@PathVariable @Positive long id, @Valid @RequestBody NameRequest request) {
        return request;
    }

    record NameRequest(@BoundedText(TextLimit.DISPLAY_NAME) String name) {}
}
