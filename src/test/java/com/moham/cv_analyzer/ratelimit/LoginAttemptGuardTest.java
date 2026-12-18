package com.moham.cv_analyzer.ratelimit;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LoginAttemptGuardTest {

    @Test
    void blocksAnAccountAfterTooManyFailuresFromAnyAddress() {
        LoginAttemptGuard guard = new LoginAttemptGuard(
                new TokenBucketRateLimiter(3, Duration.ofMinutes(15), Clock.systemUTC(), 100));

        for (int i = 0; i < 3; i++) {
            assertEquals(0, guard.secondsUntilAllowed("victim@example.com"));
            guard.recordFailure(i % 2 == 0 ? "victim@example.com" : " Victim@Example.com ");
        }

        assertTrue(guard.secondsUntilAllowed("VICTIM@example.com") > 0);
        assertEquals(0, guard.secondsUntilAllowed("other@example.com"));
    }
}
