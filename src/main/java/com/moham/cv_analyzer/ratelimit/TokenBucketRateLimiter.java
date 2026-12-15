package com.moham.cv_analyzer.ratelimit;

import java.time.Clock;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * In-memory token bucket per key (user or client IP).
 *
 * <p>Each key starts with {@code capacity} tokens. One request consumes one
 * token. Tokens refill continuously, {@code capacity} per {@code refillPeriod}.
 * When a key has no token left, the request is rejected and the caller gets
 * the number of seconds until the next token is available.
 *
 * <p>State lives in this JVM only. That fits a single instance. Several
 * instances behind a load balancer would each count separately; a shared
 * store (e.g. Redis) is needed then.
 */
public class TokenBucketRateLimiter {

    /** Result of one {@link #tryConsume(String)} call. */
    public record Decision(boolean allowed, long retryAfterSeconds) {

        static Decision allow() {
            return new Decision(true, 0);
        }

        static Decision reject(long retryAfterSeconds) {
            return new Decision(false, retryAfterSeconds);
        }
    }

    private static final class Bucket {
        private double tokens;
        private long lastRefillMillis;

        private Bucket(double tokens, long lastRefillMillis) {
            this.tokens = tokens;
            this.lastRefillMillis = lastRefillMillis;
        }
    }

    private final int capacity;
    private final double tokensPerMilli;
    private final Clock clock;
    private final int maxTrackedKeys;
    private final Map<String, Bucket> buckets = new ConcurrentHashMap<>();

    public TokenBucketRateLimiter(int capacity, Duration refillPeriod, Clock clock, int maxTrackedKeys) {
        if (capacity < 1) {
            throw new IllegalArgumentException("capacity must be at least 1");
        }
        if (refillPeriod == null || refillPeriod.isZero() || refillPeriod.isNegative()) {
            throw new IllegalArgumentException("refillPeriod must be positive");
        }
        if (maxTrackedKeys < 1) {
            throw new IllegalArgumentException("maxTrackedKeys must be at least 1");
        }
        this.capacity = capacity;
        this.tokensPerMilli = (double) capacity / refillPeriod.toMillis();
        this.clock = clock;
        this.maxTrackedKeys = maxTrackedKeys;
    }

    public Decision tryConsume(String key) {
        long now = clock.millis();
        if (buckets.size() >= maxTrackedKeys) {
            evictFullBuckets(now);
        }

        Bucket bucket = buckets.computeIfAbsent(key, ignored -> new Bucket(capacity, now));
        synchronized (bucket) {
            refill(bucket, now);
            if (bucket.tokens >= 1.0) {
                bucket.tokens -= 1.0;
                return Decision.allow();
            }
            double missingTokens = 1.0 - bucket.tokens;
            long waitMillis = (long) Math.ceil(missingTokens / tokensPerMilli);
            long waitSeconds = Math.max(1, (long) Math.ceil(waitMillis / 1000.0));
            return Decision.reject(waitSeconds);
        }
    }

    int trackedKeys() {
        return buckets.size();
    }

    private void refill(Bucket bucket, long now) {
        long elapsed = Math.max(0, now - bucket.lastRefillMillis);
        if (elapsed > 0) {
            bucket.tokens = Math.min(capacity, bucket.tokens + elapsed * tokensPerMilli);
            bucket.lastRefillMillis = now;
        }
    }

    /**
     * A bucket that has refilled completely carries no information: dropping
     * it and creating it again later gives the same result. Removing those
     * keeps memory bounded when many different keys (e.g. IPs) show up.
     */
    private void evictFullBuckets(long now) {
        buckets.entrySet().removeIf(entry -> {
            Bucket bucket = entry.getValue();
            synchronized (bucket) {
                refill(bucket, now);
                return bucket.tokens >= capacity;
            }
        });
    }
}
