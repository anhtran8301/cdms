package com.cdms.core.inbox.management;

public class InboxEventNotFoundException
        extends RuntimeException {

    public InboxEventNotFoundException(long inboxId) {

        super("Inbox event not found: " + inboxId);
    }
}