package com.cdms.core.inbox.config;

import java.time.Duration;
import java.util.Objects;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "cdms.inbox.retry")
public record InboxRetryProperties(
        int maxRetries,
        Duration initialDelay,
        Duration maxDelay,
        double jitterFactor
) {

    public InboxRetryProperties {

        Objects.requireNonNull(initialDelay);
        Objects.requireNonNull(maxDelay);

        if (maxRetries < 0 || maxRetries > 20) {
            throw new IllegalArgumentException(
                    "Max retries must be between 0 and 20"
            );
        }

        if (initialDelay.toMillis() < 1) {
            throw new IllegalArgumentException(
                    "Initial delay must be positive"
            );
        }

        if (maxDelay.compareTo(initialDelay) < 0
                || maxDelay.compareTo(Duration.ofHours(24)) > 0) {

            throw new IllegalArgumentException(
                    "Invalid maximum retry delay"
            );
        }

        if (!Double.isFinite(jitterFactor)
                || jitterFactor < 0
                || jitterFactor > 1) {

            throw new IllegalArgumentException(
                    "Jitter factor must be between 0 and 1"
            );
        }
    }
}