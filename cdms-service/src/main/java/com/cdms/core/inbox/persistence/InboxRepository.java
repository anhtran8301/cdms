package com.cdms.core.inbox.persistence;

import java.util.Optional;

import com.cdms.core.inbox.domain.InboxEvent;
import com.cdms.core.inbox.domain.InboxSubmission;
import com.cdms.core.inbox.domain.InboxSubmissionResult;

public interface InboxRepository {

    InboxSubmissionResult submit(
            InboxSubmission submission
    );

    Optional<InboxEvent> findById(long inboxId);

    Optional<InboxEvent> findByIdentity(
            int productId,
            long sourceVersion,
            String contentHash
    );

    long count();
}