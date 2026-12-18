package com.moham.cv_analyzer.ratelimit;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.time.Duration;

/**
 * Limits are set in application.properties ({@code app.rate-limit.*}).
 * The defaults below apply when a property is missing.
 */
@Configuration
public class RateLimitConfig {

    /** Upper bound of distinct users or IPs kept in memory per limiter. */
    private static final int MAX_TRACKED_KEYS = 10_000;

    @Bean
    public TokenBucketRateLimiter llmRateLimiter(
            @Value("${app.rate-limit.llm.requests:20}") int requests,
            @Value("${app.rate-limit.llm.period-minutes:60}") long periodMinutes
    ) {
        return new TokenBucketRateLimiter(
                requests, Duration.ofMinutes(periodMinutes), Clock.systemUTC(), MAX_TRACKED_KEYS);
    }

    /** PDF export: no AI call, but CPU per request; limited per user. */
    @Bean
    public TokenBucketRateLimiter exportRateLimiter(
            @Value("${app.rate-limit.export.requests:30}") int requests,
            @Value("${app.rate-limit.export.period-minutes:10}") long periodMinutes
    ) {
        return new TokenBucketRateLimiter(
                requests, Duration.ofMinutes(periodMinutes), Clock.systemUTC(), MAX_TRACKED_KEYS);
    }

    /**
     * Failed logins per account (normalized email), on top of the per-IP
     * limit: guessing one account's password from many addresses is bounded.
     */
    @Bean
    public TokenBucketRateLimiter loginAccountRateLimiter(
            @Value("${app.rate-limit.login-account.failures:10}") int failures,
            @Value("${app.rate-limit.login-account.period-minutes:15}") long periodMinutes
    ) {
        return new TokenBucketRateLimiter(
                failures, Duration.ofMinutes(periodMinutes), Clock.systemUTC(), MAX_TRACKED_KEYS);
    }

    @Bean
    public TokenBucketRateLimiter authRateLimiter(
            @Value("${app.rate-limit.auth.requests:10}") int requests,
            @Value("${app.rate-limit.auth.period-minutes:15}") long periodMinutes
    ) {
        return new TokenBucketRateLimiter(
                requests, Duration.ofMinutes(periodMinutes), Clock.systemUTC(), MAX_TRACKED_KEYS);
    }
}
