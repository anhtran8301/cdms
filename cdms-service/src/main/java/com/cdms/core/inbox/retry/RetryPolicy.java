package com.cdms.core.inbox.retry;

import java.time.Duration;
import java.util.concurrent.ThreadLocalRandom;

import org.springframework.stereotype.Component;

import com.cdms.core.inbox.config.InboxRetryProperties;
import com.cdms.core.inbox.domain.InboxStatus;

@Component
public class RetryPolicy {

    private final InboxRetryProperties properties;

    public RetryPolicy(InboxRetryProperties properties) {
        this.properties = properties;
    }

    public RetryDecision decide(
            int previousAttemptCount,
            boolean retryable
    ) {

        return decide(
                previousAttemptCount,
                retryable,
                ThreadLocalRandom.current().nextDouble()
        );
    }

    RetryDecision decide(
            int previousAttemptCount,
            boolean retryable,
            double randomValue
    ) {

        if (previousAttemptCount < 0) {
            throw new IllegalArgumentException(
                    "Attempt count must not be negative"
            );
        }

        if (!Double.isFinite(randomValue)
                || randomValue < 0
                || randomValue > 1) {

            throw new IllegalArgumentException(
                    "Invalid random value"
            );
        }

        int failures = Math.addExact(
                previousAttemptCount,
                1
        );

        if (!retryable || failures > properties.maxRetries()) {

            return new RetryDecision(
                    InboxStatus.DEAD,
                    failures,
                    Duration.ZERO
            );
        }

        long maxMillis = properties.maxDelay().toMillis();

        long nominalMillis = properties.initialDelay().toMillis();

        for (int i = 1; i < failures; i++) {

            nominalMillis = Math.min(
                    maxMillis,
                    nominalMillis * 2
            );
        }

        double jitterMultiplier =
                1 + properties.jitterFactor()
                        * (2 * randomValue - 1);

        long delayMillis = Math.max(
                1,
                Math.min(
                        maxMillis,
                        Math.round(nominalMillis * jitterMultiplier)
                )
        );

        return new RetryDecision(
                InboxStatus.RETRY,
                failures,
                Duration.ofMillis(delayMillis)
        );
    }
}