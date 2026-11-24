package com.project.lovesecret.common.controller;

import com.project.lovesecret.common.error.ApiError;
import com.project.lovesecret.common.error.ErrorCode;
import com.project.lovesecret.common.web.RequestIdFilter;
import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.webmvc.error.ErrorController;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Answers the container's {@code /error} dispatch with the same {@link ApiError} body as every other
 * error. It is reached by failures that never get to a controller, e.g. a database error inside a
 * security filter (remember-me, session check). Replaces Spring Boot's default error body, which has
 * another shape and no {@code traceId}.
 */
@RestController
public class ApiErrorController implements ErrorController {

    private static final Logger log = LoggerFactory.getLogger(ApiErrorController.class);

    @RequestMapping("/error")
    public ResponseEntity<ApiError> error(HttpServletRequest request) {
        Object statusAttribute = request.getAttribute(RequestDispatcher.ERROR_STATUS_CODE);
        if (!(statusAttribute instanceof Integer status)) {
            // Someone opened /error directly: there is no error to report.
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(ApiError.of(ErrorCode.NOT_FOUND));
        }
        HttpStatus httpStatus = HttpStatus.resolve(status);
        if (httpStatus == null || httpStatus.is5xxServerError()) {
            String traceId = (String) request.getAttribute(RequestIdFilter.ATTRIBUTE);
            Object failure = request.getAttribute(RequestDispatcher.ERROR_EXCEPTION);
            log.error("Request failed outside the controllers (traceId={})", traceId, failure);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(ApiError.withTraceId(ErrorCode.INTERNAL_ERROR, traceId));
        }
        return ResponseEntity.status(httpStatus).body(ApiError.of(ErrorCode.forClientStatus(status)));
    }
}
