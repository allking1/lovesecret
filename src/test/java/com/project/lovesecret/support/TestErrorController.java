package com.project.lovesecret.support;

import com.project.lovesecret.common.error.BusinessException;
import com.project.lovesecret.common.error.ErrorCode;
import com.project.lovesecret.common.validation.BoundedText;
import com.project.lovesecret.common.validation.TextLimit;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import java.sql.SQLException;
import org.hibernate.exception.ConstraintViolationException;
import org.hibernate.exception.ConstraintViolationException.ConstraintKind;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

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

    @GetMapping("/api/test/gone")
    void gone() {
        throw new ResponseStatusException(HttpStatus.GONE);
    }

    @GetMapping("/api/test/field-error")
    void fieldError() {
        throw BusinessException.onField(ErrorCode.VALIDATION_ERROR, "name");
    }

    /** A UNIQUE violation that {@link TestConstraintErrors} maps to a business error. */
    @GetMapping("/api/test/mapped-duplicate")
    void mappedDuplicate() {
        throw dataIntegrity(ConstraintKind.UNIQUE, "test_table.uk_test_name");
    }

    @GetMapping("/api/test/unmapped-duplicate")
    void unmappedDuplicate() {
        throw dataIntegrity(ConstraintKind.UNIQUE, "test_table.uk_test_other");
    }

    @GetMapping("/api/test/check-violation")
    void checkViolation() {
        throw dataIntegrity(ConstraintKind.CHECK, "test_table.ck_test_positive");
    }

    private static DataIntegrityViolationException dataIntegrity(ConstraintKind kind, String constraint) {
        SQLException sql = new SQLException("Duplicate entry 'x' for key '" + constraint + "'", "23000", 1062);
        return new DataIntegrityViolationException(
                "could not execute statement",
                new ConstraintViolationException("insert failed", sql, kind, constraint));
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
