package com.moham.cv_analyzer.ratelimit;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import java.util.Locale;

/**
 * Counts failed logins per account. The per-IP limit of {@link RateLimitFilter}
 * does not stop guessing one account's password from many addresses; this
 * does. Only failures count, so a user who logs in correctly is not slowed
 * down by others; someone who knows an address can still block its logins for
 * one period by failing on purpose, which is the usual trade-off.
 */
@Component
public class LoginAttemptGuard {

    private final TokenBucketRateLimiter limiter;

    public LoginAttemptGuard(@Qualifier("loginAccountRateLimiter") TokenBucketRateLimiter limiter) {
        this.limiter = limiter;
    }

    /** Seconds until this account may try again; 0 when it may try now. */
    public long secondsUntilAllowed(String email) {
        TokenBucketRateLimiter.Decision decision = limiter.peek(key(email));
        return decision.allowed() ? 0 : decision.retryAfterSeconds();
    }

    public void recordFailure(String email) {
        limiter.tryConsume(key(email));
    }

    private static String key(String email) {
        return "login:" + (email == null ? "" : email.trim().toLowerCase(Locale.ROOT));
    }
}
