package com.moham.cv_analyzer.ratelimit;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TokenBucketRateLimiterTest {

    /** A clock the test moves forward by hand. */
    private static final class MutableClock extends Clock {
        private Instant now = Instant.parse("2026-12-15T12:00:00Z");

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    @Test
    void allowsUpToCapacityThenRejectsWithRetryAfter() {
        MutableClock clock = new MutableClock();
        TokenBucketRateLimiter limiter = new TokenBucketRateLimiter(3, Duration.ofMinutes(60), clock, 100);

        assertTrue(limiter.tryConsume("user:a").allowed());
        assertTrue(limiter.tryConsume("user:a").allowed());
        assertTrue(limiter.tryConsume("user:a").allowed());

        TokenBucketRateLimiter.Decision rejected = limiter.tryConsume("user:a");
        assertFalse(rejected.allowed());
        // 3 tokens per 60 minutes = one token every 20 minutes.
        assertEquals(20 * 60, rejected.retryAfterSeconds());
    }

    @Test
    void refillsOverTime() {
        MutableClock clock = new MutableClock();
        TokenBucketRateLimiter limiter = new TokenBucketRateLimiter(3, Duration.ofMinutes(60), clock, 100);
        for (int i = 0; i < 3; i++) {
            limiter.tryConsume("user:a");
        }
        assertFalse(limiter.tryConsume("user:a").allowed());

        clock.advance(Duration.ofMinutes(19));
        assertFalse(limiter.tryConsume("user:a").allowed());

        clock.advance(Duration.ofMinutes(1).plusSeconds(1));
        assertTrue(limiter.tryConsume("user:a").allowed());
        assertFalse(limiter.tryConsume("user:a").allowed());
    }

    @Test
    void neverRefillsAboveCapacity() {
        MutableClock clock = new MutableClock();
        TokenBucketRateLimiter limiter = new TokenBucketRateLimiter(2, Duration.ofMinutes(10), clock, 100);
        limiter.tryConsume("user:a");

        clock.advance(Duration.ofDays(1));

        assertTrue(limiter.tryConsume("user:a").allowed());
        assertTrue(limiter.tryConsume("user:a").allowed());
        assertFalse(limiter.tryConsume("user:a").allowed());
    }

    @Test
    void keysAreIndependent() {
        MutableClock clock = new MutableClock();
        TokenBucketRateLimiter limiter = new TokenBucketRateLimiter(1, Duration.ofMinutes(60), clock, 100);

        assertTrue(limiter.tryConsume("user:a").allowed());
        assertFalse(limiter.tryConsume("user:a").allowed());
        assertTrue(limiter.tryConsume("user:b").allowed());
    }

    @Test
    void evictsOnlyFullyRefilledKeysWhenTrackingLimitIsReached() {
        MutableClock clock = new MutableClock();
        TokenBucketRateLimiter limiter = new TokenBucketRateLimiter(1, Duration.ofMinutes(10), clock, 2);

        limiter.tryConsume("ip:1");
        limiter.tryConsume("ip:2");
        assertEquals(2, limiter.trackedKeys());

        // Both keys are still empty: nothing can be evicted. The new key is
        // rejected instead of growing the map past its limit.
        TokenBucketRateLimiter.Decision full = limiter.tryConsume("ip:3");
        assertFalse(full.allowed());
        assertEquals(TokenBucketRateLimiter.FULL_RETRY_AFTER_SECONDS, full.retryAfterSeconds());
        assertEquals(2, limiter.trackedKeys());
        assertFalse(limiter.tryConsume("ip:1").allowed());

        clock.advance(Duration.ofMinutes(10));
        limiter.tryConsume("ip:4");
        // ip:1, ip:2 and ip:3 had refilled completely and were dropped.
        assertEquals(1, limiter.trackedKeys());
    }

    @Test
    void mapNeverGrowsPastTheLimit() {
        MutableClock clock = new MutableClock();
        TokenBucketRateLimiter limiter = new TokenBucketRateLimiter(1, Duration.ofMinutes(10), clock, 3);

        for (int i = 0; i < 50; i++) {
            limiter.tryConsume("ip:" + i);
            clock.advance(Duration.ofMillis(10));
        }
        assertTrue(limiter.trackedKeys() <= 3);
    }

    @Test
    void expensiveRequestsConsumeSeveralTokens() {
        MutableClock clock = new MutableClock();
        TokenBucketRateLimiter limiter = new TokenBucketRateLimiter(4, Duration.ofMinutes(60), clock, 100);

        assertTrue(limiter.tryConsume("user:a", 3).allowed());
        assertTrue(limiter.tryConsume("user:a").allowed());
        TokenBucketRateLimiter.Decision rejected = limiter.tryConsume("user:a", 3);
        assertFalse(rejected.allowed());
        // 3 tokens missing at 4 per hour: 45 minutes.
        assertTrue(rejected.retryAfterSeconds() >= 45 * 60 && rejected.retryAfterSeconds() <= 45 * 60 + 1);
    }

    @Test
    void costAboveCapacityCountsAsCapacity() {
        MutableClock clock = new MutableClock();
        TokenBucketRateLimiter limiter = new TokenBucketRateLimiter(2, Duration.ofMinutes(60), clock, 100);

        assertTrue(limiter.tryConsume("user:a", 3).allowed());
        assertFalse(limiter.tryConsume("user:a").allowed());
        assertThrows(IllegalArgumentException.class, () -> limiter.tryConsume("user:a", 0));
    }

    @Test
    void rejectsInvalidConfiguration() {
        Clock clock = Clock.systemUTC();
        assertThrows(IllegalArgumentException.class,
                () -> new TokenBucketRateLimiter(0, Duration.ofMinutes(1), clock, 10));
        assertThrows(IllegalArgumentException.class,
                () -> new TokenBucketRateLimiter(1, Duration.ZERO, clock, 10));
        assertThrows(IllegalArgumentException.class,
                () -> new TokenBucketRateLimiter(1, Duration.ofMinutes(1), clock, 0));
    }
}
