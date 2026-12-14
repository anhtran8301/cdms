package com.cdms.core.inbox.domain;

public enum InboxStatus {

    PENDING,
    PROCESSING,
    COMPLETED,
    RETRY,
    DEAD;

    public boolean isTerminal() {

        return this == COMPLETED
                || this == DEAD;
    }

    public boolean isClaimable() {

        return this == PENDING
                || this == RETRY;
    }
}