package com.moham.cv_analyzer.ratelimit;

import java.time.Clock;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * In-memory token bucket per key (user or client IP).
 *
 * <p>Each key starts with {@code capacity} tokens. A request consumes one
 * token, or more if it is expensive ({@link #tryConsume(String, int)}). Tokens refill continuously, {@code capacity} per {@code refillPeriod}.
 * When a key has no token left, the request is rejected and the caller gets
 * the number of seconds until the next token is available.
 *
 * <p>State lives in this JVM only. That fits a single instance. Several
 * instances behind a load balancer would each count separately; a shared
 * store (e.g. Redis) is needed then.
 *
 * <p>Memory is bounded: at most {@code maxTrackedKeys} keys are kept. When
 * the map is full, fully refilled buckets are dropped (at most once per
 * second). If it is still full, the bucket used longest ago is dropped. A
 * flood of new IPs therefore cannot grow the map, and it cannot lock out
 * every new visitor either (which rejecting new keys did). The cost: a key
 * dropped this way starts again with a full bucket.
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
        /** Last request for this key; eviction refills buckets, so it cannot use lastRefillMillis. */
        private long lastUsedMillis;

        private Bucket(double tokens, long lastRefillMillis) {
            this.tokens = tokens;
            this.lastRefillMillis = lastRefillMillis;
            this.lastUsedMillis = lastRefillMillis;
        }
    }

    private final int capacity;
    private final double tokensPerMilli;
    private final Clock clock;
    private final int maxTrackedKeys;
    private final Map<String, Bucket> buckets = new ConcurrentHashMap<>();
    private final AtomicLong lastEvictionMillis = new AtomicLong(Long.MIN_VALUE);

    private static final long EVICTION_INTERVAL_MILLIS = 1000;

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
        return tryConsume(key, 1);
    }

    /**
     * Consumes {@code cost} tokens at once. A cost above the capacity is
     * treated as the capacity, otherwise the request could never pass.
     */
    public Decision tryConsume(String key, int cost) {
        if (cost < 1) {
            throw new IllegalArgumentException("cost must be at least 1");
        }
        double needed = Math.min(cost, capacity);
        long now = clock.millis();

        Bucket bucket = buckets.get(key);
        if (bucket == null) {
            if (buckets.size() >= maxTrackedKeys) {
                evictFullBucketsAtMostOncePerInterval(now);
                while (buckets.size() >= maxTrackedKeys && evictLeastRecentlyUsed()) {
                    // one bucket per round; usually a single one
                }
            }
            bucket = buckets.computeIfAbsent(key, ignored -> new Bucket(capacity, now));
        }
        synchronized (bucket) {
            refill(bucket, now);
            bucket.lastUsedMillis = now;
            if (bucket.tokens >= needed) {
                bucket.tokens -= needed;
                return Decision.allow();
            }
            return Decision.reject(secondsFor(needed - bucket.tokens));
        }
    }

    /**
     * Whether one token is available, without taking it. A key that is not
     * tracked has a full bucket.
     */
    public Decision peek(String key) {
        Bucket bucket = buckets.get(key);
        if (bucket == null) {
            return Decision.allow();
        }
        synchronized (bucket) {
            refill(bucket, clock.millis());
            return bucket.tokens >= 1.0 ? Decision.allow() : Decision.reject(secondsFor(1.0 - bucket.tokens));
        }
    }

    private long secondsFor(double missingTokens) {
        long waitMillis = (long) Math.ceil(missingTokens / tokensPerMilli);
        return Math.max(1, (long) Math.ceil(waitMillis / 1000.0));
    }

    /** Drops the bucket that was used longest ago. False when the map is empty. */
    private boolean evictLeastRecentlyUsed() {
        String oldestKey = null;
        long oldest = Long.MAX_VALUE;
        for (Map.Entry<String, Bucket> entry : buckets.entrySet()) {
            long used;
            synchronized (entry.getValue()) {
                used = entry.getValue().lastUsedMillis;
            }
            if (used < oldest) {
                oldest = used;
                oldestKey = entry.getKey();
            }
        }
        return oldestKey != null && buckets.remove(oldestKey) != null;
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

    private void evictFullBucketsAtMostOncePerInterval(long now) {
        long last = lastEvictionMillis.get();
        if (last != Long.MIN_VALUE && now - last < EVICTION_INTERVAL_MILLIS) {
            return;
        }
        if (lastEvictionMillis.compareAndSet(last, now)) {
            evictFullBuckets(now);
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
