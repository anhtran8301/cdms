package com.cdms.core.inbox.management;

import java.time.Instant;
import java.util.Objects;

import com.cdms.core.inbox.domain.InboxStatus;

public record InboxReplayResult(
        long inboxId,
        InboxStatus status,
        int attemptCount,
        Instant nextRetryAt
) {

    public InboxReplayResult {

        if (inboxId <= 0) {
            throw new IllegalArgumentException(
                    "Inbox ID must be positive"
            );
        }

        Objects.requireNonNull(status);
        Objects.requireNonNull(nextRetryAt);

        if (status != InboxStatus.PENDING
                || attemptCount != 0) {

            throw new IllegalArgumentException(
                    "Invalid replay result"
            );
        }
    }
}