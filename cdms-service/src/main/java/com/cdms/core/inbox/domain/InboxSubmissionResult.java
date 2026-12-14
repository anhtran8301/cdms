package com.cdms.core.inbox.domain;

import java.util.Objects;

public record InboxSubmissionResult(

        long inboxId,

        boolean newlyAccepted,

        InboxStatus status

) {

    public InboxSubmissionResult {

        if (inboxId <= 0) {

            throw new IllegalArgumentException(
                    "Inbox ID must be positive"
            );
        }

        Objects.requireNonNull(status);
    }
}