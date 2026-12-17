package com.cdms.core.inbox.retry;

import java.time.Duration;
import java.util.List;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import org.junit.jupiter.api.Test;

import com.cdms.core.inbox.config.InboxRetryProperties;
import com.cdms.core.inbox.domain.InboxStatus;

class RetryPolicyTest {

    private final RetryPolicy policy =
            new RetryPolicy(
                    new InboxRetryProperties(
                            5,
                            Duration.ofSeconds(1),
                            Duration.ofSeconds(30),
                            0.2
                    )
            );

    @Test
    void shouldCalculateFirstRetry() {

        var result = policy.decide(0, true, 0.5);

        assertEquals(InboxStatus.RETRY, result.status());
        assertEquals(1, result.attemptCount());
        assertEquals(Duration.ofSeconds(1), result.delay());
    }

    @Test
    void shouldCalculateExponentialDelays() {

        var delays = IntStream.range(0, 5)
                .mapToObj(i -> policy.decide(i, true, 0.5))
                .map(result -> result.delay().toSeconds())
                .toList();

        assertEquals(
                List.of(1L, 2L, 4L, 8L, 16L),
                delays
        );
    }

    @Test
    void shouldBecomeDeadAfterFiveRetries() {

        var result = policy.decide(5, true, 0.5);

        assertEquals(InboxStatus.DEAD, result.status());
        assertEquals(6, result.attemptCount());
        assertEquals(Duration.ZERO, result.delay());
    }

    @Test
    void shouldNotRetryPermanentFailure() {

        var result = policy.decide(0, false, 0.5);

        assertEquals(InboxStatus.DEAD, result.status());
        assertEquals(1, result.attemptCount());
    }

    @Test
    void shouldApplyMinimumJitter() {

        var result = policy.decide(0, true, 0);

        assertEquals(
                Duration.ofMillis(800),
                result.delay()
        );
    }

    @Test
    void shouldApplyMaximumJitter() {

        var result = policy.decide(0, true, 1);

        assertEquals(
                Duration.ofMillis(1200),
                result.delay()
        );
    }

    @Test
    void shouldRespectMaximumDelayIncludingJitter() {

        var cappedPolicy = new RetryPolicy(
                new InboxRetryProperties(
                        10,
                        Duration.ofSeconds(1),
                        Duration.ofSeconds(30),
                        0.2
                )
        );

        var result = cappedPolicy.decide(8, true, 1);

        assertEquals(
                Duration.ofSeconds(30),
                result.delay()
        );
    }

    @Test
    void shouldSupportDisabledRetries() {

        var noRetryPolicy = new RetryPolicy(
                new InboxRetryProperties(
                        0,
                        Duration.ofSeconds(1),
                        Duration.ofSeconds(30),
                        0
                )
        );

        assertEquals(
                InboxStatus.DEAD,
                noRetryPolicy.decide(0, true).status()
        );
    }

    @Test
    void shouldRejectNegativeAttemptCount() {

        assertThrows(
                IllegalArgumentException.class,
                () -> policy.decide(-1, true)
        );
    }

    @Test
    void shouldRejectInvalidJitterConfiguration() {

        assertThrows(
                IllegalArgumentException.class,
                () -> new InboxRetryProperties(
                        5,
                        Duration.ofSeconds(1),
                        Duration.ofSeconds(30),
                        1.5
                )
        );
    }
}