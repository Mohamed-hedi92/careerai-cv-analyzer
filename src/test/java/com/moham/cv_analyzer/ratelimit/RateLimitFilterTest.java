package com.moham.cv_analyzer.ratelimit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.Clock;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RateLimitFilterTest {

    private final RateLimitFilter filter = new RateLimitFilter(
            new TokenBucketRateLimiter(2, Duration.ofMinutes(60), Clock.systemUTC(), 100),
            new TokenBucketRateLimiter(2, Duration.ofMinutes(15), Clock.systemUTC(), 100)
    );

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void llmEndpointIsLimitedPerUserAndAnswers429WithRetryAfter() throws Exception {
        authenticateAs("alice@example.com");

        assertPassed(post("/api/analysis", "10.0.0.1"));
        assertPassed(post("/api/cv-profiles/extract", "10.0.0.1"));

        MockHttpServletResponse rejected = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();
        filter.doFilter(post("/api/cover-letters/generate", "10.0.0.1"), rejected, chain);

        assertNull(chain.getRequest(), "a rejected request must not reach the controller");
        assertEquals(429, rejected.getStatus());
        assertNotNull(rejected.getHeader("Retry-After"));
        assertTrue(Long.parseLong(rejected.getHeader("Retry-After")) > 0);
        assertTrue(rejected.getContentType().startsWith("application/json"));
        assertTrue(rejected.getContentAsString().contains("\"error\""));
    }

    @Test
    void llmLimitIsPerUserNotPerIp() throws Exception {
        authenticateAs("alice@example.com");
        assertPassed(post("/api/analysis", "10.0.0.1"));
        assertPassed(post("/api/analysis", "10.0.0.1"));
        assertRejected(post("/api/analysis", "10.0.0.1"));

        authenticateAs("bob@example.com");
        assertPassed(post("/api/analysis", "10.0.0.1"));
    }

    @Test
    void unauthenticatedLlmCallsAreNotCountedHere() throws Exception {
        SecurityContextHolder.getContext().setAuthentication(new AnonymousAuthenticationToken(
                "key", "anonymousUser", AuthorityUtils.createAuthorityList("ROLE_ANONYMOUS")));

        for (int i = 0; i < 5; i++) {
            assertPassed(post("/api/analysis", "10.0.0.1"));
        }
    }

    @Test
    void loginIsLimitedPerIp() throws Exception {
        assertPassed(post("/api/auth/login", "10.0.0.1"));
        assertPassed(post("/api/auth/register", "10.0.0.1"));
        assertRejected(post("/api/auth/login", "10.0.0.1"));

        assertPassed(post("/api/auth/login", "10.0.0.2"));
    }

    @Test
    void otherMethodsAndPathsAreNotLimited() throws Exception {
        authenticateAs("alice@example.com");
        for (int i = 0; i < 5; i++) {
            MockHttpServletRequest get = new MockHttpServletRequest("GET", "/api/cv-profiles/1");
            get.setRemoteAddr("10.0.0.1");
            assertPassed(get);
            assertPassed(post("/api/auth/logout", "10.0.0.1"));
        }
    }

    @Test
    void trailingSlashDoesNotBypassTheLimit() throws Exception {
        authenticateAs("alice@example.com");
        assertPassed(post("/api/analysis/", "10.0.0.1"));
        assertPassed(post("/api/analysis", "10.0.0.1"));
        assertRejected(post("/api/analysis/", "10.0.0.1"));
    }

    @Test
    void requirementExtractionCountsAsLlmCall() throws Exception {
        authenticateAs("alice@example.com");
        assertPassed(post("/api/job-requirements/extract", "10.0.0.1"));
        assertPassed(post("/api/cover-letters/generate", "10.0.0.1"));
        assertRejected(post("/api/job-requirements/extract", "10.0.0.1"));
    }

    @Test
    void coverLetterCountsOnePerPossibleAiCall() throws Exception {
        RateLimitFilter costly = new RateLimitFilter(
                new TokenBucketRateLimiter(4, Duration.ofMinutes(60), Clock.systemUTC(), 100),
                new TokenBucketRateLimiter(2, Duration.ofMinutes(15), Clock.systemUTC(), 100),
                3);
        authenticateAs("alice@example.com");

        MockFilterChain first = new MockFilterChain();
        costly.doFilter(post("/api/cover-letters/generate", "10.0.0.1"), new MockHttpServletResponse(), first);
        assertNotNull(first.getRequest());

        MockFilterChain analysis = new MockFilterChain();
        costly.doFilter(post("/api/analysis", "10.0.0.1"), new MockHttpServletResponse(), analysis);
        assertNotNull(analysis.getRequest());

        MockHttpServletResponse rejected = new MockHttpServletResponse();
        MockFilterChain second = new MockFilterChain();
        costly.doFilter(post("/api/cover-letters/generate", "10.0.0.1"), rejected, second);
        assertNull(second.getRequest());
        assertEquals(429, rejected.getStatus());
    }

    @Test
    void pdfExportHasItsOwnPerUserLimitAndDoesNotUseTheAiQuota() throws Exception {
        TokenBucketRateLimiter llm = new TokenBucketRateLimiter(1, Duration.ofMinutes(60), Clock.systemUTC(), 100);
        RateLimitFilter withExport = new RateLimitFilter(
                llm,
                new TokenBucketRateLimiter(2, Duration.ofMinutes(15), Clock.systemUTC(), 100),
                new TokenBucketRateLimiter(2, Duration.ofMinutes(10), Clock.systemUTC(), 100),
                1);
        authenticateAs("alice@example.com");

        for (int i = 0; i < 2; i++) {
            MockFilterChain chain = new MockFilterChain();
            withExport.doFilter(post("/api/cover-letters/pdf", "10.0.0.1"), new MockHttpServletResponse(), chain);
            assertNotNull(chain.getRequest());
        }
        MockHttpServletResponse rejected = new MockHttpServletResponse();
        MockFilterChain third = new MockFilterChain();
        withExport.doFilter(post("/api/cover-letters/pdf", "10.0.0.1"), rejected, third);
        assertNull(third.getRequest());
        assertEquals(429, rejected.getStatus());

        // The AI quota is untouched.
        assertTrue(llm.tryConsume("user:alice@example.com").allowed());
    }

    @Test
    void encodedOrSlashedPathsAreCountedLikeThePlainPath() throws Exception {
        RateLimitFilter strict = new RateLimitFilter(
                new TokenBucketRateLimiter(5, Duration.ofMinutes(60), Clock.systemUTC(), 100),
                new TokenBucketRateLimiter(1, Duration.ofMinutes(15), Clock.systemUTC(), 100));

        MockFilterChain first = new MockFilterChain();
        strict.doFilter(post("/api/auth/l%6Fgin", "10.0.0.9"), new MockHttpServletResponse(), first);
        assertNotNull(first.getRequest());

        for (String path : new String[] {"/api/auth/login", "/api/auth/l%6Fgin", "/api/auth/login/",
                "/api/auth/login;x=1"}) {
            MockHttpServletResponse rejected = new MockHttpServletResponse();
            MockFilterChain chain = new MockFilterChain();
            strict.doFilter(post(path, "10.0.0.9"), rejected, chain);
            assertNull(chain.getRequest(), path);
            assertEquals(429, rejected.getStatus(), path);
        }
    }

    private static MockHttpServletRequest post(String uri, String remoteAddr) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", uri);
        request.setRemoteAddr(remoteAddr);
        return request;
    }

    private static void authenticateAs(String email) {
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(
                        email, null, AuthorityUtils.createAuthorityList("ROLE_USER")));
    }

    private void assertPassed(MockHttpServletRequest request) throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();
        filter.doFilter(request, response, chain);
        assertNotNull(chain.getRequest(), "request should reach the controller: " + request.getRequestURI());
        assertEquals(200, response.getStatus());
    }

    private void assertRejected(MockHttpServletRequest request) throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();
        filter.doFilter(request, response, chain);
        assertNull(chain.getRequest(), "request should be blocked: " + request.getRequestURI());
        assertEquals(429, response.getStatus());
    }
}
