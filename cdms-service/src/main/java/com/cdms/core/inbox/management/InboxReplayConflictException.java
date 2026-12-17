package com.cdms.core.inbox.management;

import com.cdms.core.inbox.domain.InboxStatus;

public class InboxReplayConflictException
        extends RuntimeException {

    public InboxReplayConflictException(
            long inboxId,
            InboxStatus status
    ) {

        super(
                "Inbox event " + inboxId
                        + " cannot be replayed from status "
                        + status
        );
    }
}