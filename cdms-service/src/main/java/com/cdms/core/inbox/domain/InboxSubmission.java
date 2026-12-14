package com.cdms.core.inbox.domain;

import java.util.Objects;

import com.cdms.core.change.domain.ProductEvent;

public record InboxSubmission(

        ProductEvent event,

        String contentHash

) {

    public InboxSubmission {

        Objects.requireNonNull(event);
        Objects.requireNonNull(contentHash);

        if (!contentHash.matches(
                "^[0-9a-f]{64}$"
        )) {

            throw new IllegalArgumentException(
                    "Invalid SHA-256 content hash"
            );
        }
    }

    public int productId() {

        return event.productId();
    }

    public long sourceVersion() {

        return event.sourceVersion();
    }
}