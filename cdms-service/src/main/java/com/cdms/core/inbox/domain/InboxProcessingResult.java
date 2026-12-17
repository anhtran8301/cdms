package com.cdms.core.inbox.domain;

import java.util.Objects;

import com.cdms.core.change.domain.ProcessingOutcome;

public record InboxProcessingResult(

        long inboxId,

        ProcessingOutcome outcome

) {

    public InboxProcessingResult {

        if (inboxId <= 0) {

            throw new IllegalArgumentException(
                    "Inbox ID must be positive"
            );
        }

        Objects.requireNonNull(outcome);
    }
}