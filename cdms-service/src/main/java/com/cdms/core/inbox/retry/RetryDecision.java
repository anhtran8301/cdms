package com.cdms.core.inbox.retry;

import java.time.Duration;
import java.util.Objects;

import com.cdms.core.inbox.domain.InboxStatus;

public record RetryDecision(
        InboxStatus status,
        int attemptCount,
        Duration delay
) {

    public RetryDecision {

        Objects.requireNonNull(status);
        Objects.requireNonNull(delay);

        if (status != InboxStatus.RETRY
                && status != InboxStatus.DEAD) {

            throw new IllegalArgumentException(
                    "Invalid failure status"
            );
        }

        if (attemptCount < 1 || delay.isNegative()) {
            throw new IllegalArgumentException(
                    "Invalid retry decision"
            );
        }

        if (status == InboxStatus.DEAD && !delay.isZero()) {
            throw new IllegalArgumentException(
                    "Dead event cannot have retry delay"
            );
        }
    }
}