package com.project.lovesecret.common.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Gives every request an id, written in each log line ({@code logging.pattern.level}) and returned
 * as the {@value #HEADER} header and as {@code traceId} in 5xx error bodies. A user can report the
 * id and we find the full error in the log, while the response itself reveals nothing internal.
 *
 * <p>Runs before Spring Security so security log lines carry the id too. A client-sent id is ignored:
 * it could forge or flood log correlation.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestIdFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-Request-Id";

    /** MDC key; also read by {@code GlobalExceptionHandler} for the error body. */
    public static final String MDC_KEY = "traceId";

    /** Request attribute with the same id; the MDC is already cleared when the container forwards to /error. */
    public static final String ATTRIBUTE = RequestIdFilter.class.getName() + ".id";

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String id = UUID.randomUUID().toString().replace("-", "").substring(0, 16);
        MDC.put(MDC_KEY, id);
        request.setAttribute(ATTRIBUTE, id); // still readable in the later /error dispatch
        response.setHeader(HEADER, id);
        try {
            chain.doFilter(request, response);
        } finally {
            MDC.remove(MDC_KEY);
        }
    }

    /** Id of the request being handled on this thread, or {@code null} outside a request. */
    public static String currentId() {
        return MDC.get(MDC_KEY);
    }
}
