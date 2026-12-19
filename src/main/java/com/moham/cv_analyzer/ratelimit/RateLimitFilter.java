package com.moham.cv_analyzer.ratelimit;

import com.moham.cv_analyzer.i18n.ApiMessages;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.UrlPathHelper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Set;

/**
 * Limits expensive and abuse-prone POST endpoints.
 *
 * <ul>
 *   <li>LLM endpoints: per authenticated user. Every call costs tokens on the
 *       shared API key. A cover letter counts as several requests, one per
 *       AI call it can make (draft, fact check, revision).</li>
 *   <li>Login and registration: per client IP, against password guessing and
 *       mass sign-ups.</li>
 * </ul>
 *
 * <p>Registered inside the Spring Security chain after the authorization
 * filter (see {@code SecurityConfig}), so the user is already known and
 * unauthenticated requests never reach it. It is deliberately not a Spring
 * bean: Spring Boot would otherwise register it a second time as a plain
 * servlet filter.
 *
 * <p>The client IP is {@link HttpServletRequest#getRemoteAddr()}. Behind a
 * reverse proxy, set {@code server.forward-headers-strategy} so that this is
 * the real client address and not the proxy.
 */
public class RateLimitFilter extends OncePerRequestFilter {

    static final String COVER_LETTER_PATH = "/api/cover-letters/generate";

    static final Set<String> LLM_PATHS = Set.of(
            "/api/analysis",
            "/api/cv-profiles/extract",
            COVER_LETTER_PATH,
            "/api/job-requirements/extract"
    );

    /** Endpoints without an AI call that still cost CPU: own per-user bucket. */
    static final Set<String> EXPORT_PATHS = Set.of(
            "/api/cover-letters/pdf"
    );

    static final Set<String> AUTH_PATHS = Set.of(
            "/api/auth/login",
            "/api/auth/register",
            "/api/auth/password-reset/request",
            "/api/auth/password-reset/confirm"
    );

    private final TokenBucketRateLimiter llmLimiter;
    private final TokenBucketRateLimiter authLimiter;
    private final TokenBucketRateLimiter exportLimiter;
    private final int coverLetterCost;

    public RateLimitFilter(TokenBucketRateLimiter llmLimiter, TokenBucketRateLimiter authLimiter) {
        this(llmLimiter, authLimiter, null, 1);
    }

    public RateLimitFilter(
            TokenBucketRateLimiter llmLimiter, TokenBucketRateLimiter authLimiter, int coverLetterCost) {
        this(llmLimiter, authLimiter, null, coverLetterCost);
    }

    /** @param exportLimiter per-user limit for {@link #EXPORT_PATHS}; null: not limited */
    public RateLimitFilter(TokenBucketRateLimiter llmLimiter, TokenBucketRateLimiter authLimiter,
                           TokenBucketRateLimiter exportLimiter, int coverLetterCost) {
        if (coverLetterCost < 1) {
            throw new IllegalArgumentException("coverLetterCost must be at least 1");
        }
        this.llmLimiter = llmLimiter;
        this.authLimiter = authLimiter;
        this.exportLimiter = exportLimiter;
        this.coverLetterCost = coverLetterCost;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        if (!"POST".equalsIgnoreCase(request.getMethod())) {
            return true;
        }
        String path = pathWithinApplication(request);
        return !LLM_PATHS.contains(path) && !AUTH_PATHS.contains(path)
                && !(exportLimiter != null && EXPORT_PATHS.contains(path));
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {

        String path = pathWithinApplication(request);
        TokenBucketRateLimiter.Decision decision;

        if (LLM_PATHS.contains(path) || EXPORT_PATHS.contains(path)) {
            Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
            if (authentication == null
                    || !authentication.isAuthenticated()
                    || authentication instanceof AnonymousAuthenticationToken) {
                // Authorization rejects these anyway; nothing to count.
                filterChain.doFilter(request, response);
                return;
            }
            String user = "user:" + authentication.getName();
            if (EXPORT_PATHS.contains(path)) {
                decision = exportLimiter.tryConsume(user);
            } else {
                int cost = COVER_LETTER_PATH.equals(path) ? coverLetterCost : 1;
                decision = llmLimiter.tryConsume(user, cost);
            }
        } else {
            decision = authLimiter.tryConsume("ip:" + request.getRemoteAddr());
        }

        if (decision.allowed()) {
            filterChain.doFilter(request, response);
            return;
        }

        writeTooManyRequests(request, response, decision.retryAfterSeconds());
    }

    private static void writeTooManyRequests(
            HttpServletRequest request, HttpServletResponse response, long retryAfterSeconds)
            throws IOException {
        response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
        response.setHeader(HttpHeaders.RETRY_AFTER, Long.toString(retryAfterSeconds));
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        String message = ApiMessages.forRequest(
                "Zu viele Anfragen. Bitte versuche es in " + retryAfterSeconds + " Sekunden erneut.", request);
        // Fixed text with a number: no quotes or backslashes to escape.
        response.getWriter().write("{\"error\":\"" + message + "\"}");
    }

    private static final UrlPathHelper PATH_HELPER = new UrlPathHelper();

    /**
     * The path as the router sees it: percent-decoded, without ";..."
     * parameters and without a trailing slash. Comparing the raw request URI
     * let "/api/auth/l%6Fgin" reach the login handler without being counted.
     */
    static String pathWithinApplication(HttpServletRequest request) {
        String uri = PATH_HELPER.getPathWithinApplication(request);
        while (uri.length() > 1 && uri.endsWith("/")) {
            uri = uri.substring(0, uri.length() - 1);
        }
        if (uri.length() > 1 && uri.endsWith("/")) {
            uri = uri.substring(0, uri.length() - 1);
        }
        return uri;
    }
}
