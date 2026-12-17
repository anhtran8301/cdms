package com.cdms.core.inbox.persistence;

import java.time.Instant;
import java.util.Optional;

import com.cdms.core.change.domain.ProcessingResult;
import com.cdms.core.inbox.domain.InboxEvent;
import com.cdms.core.inbox.domain.InboxSubmission;
import com.cdms.core.inbox.domain.InboxSubmissionResult;
import com.cdms.core.inbox.retry.RetryDecision;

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

    Optional<InboxEvent> claimNext();

    void markProcessing(long inboxId);

    void markCompleted(
            long inboxId,
            ProcessingResult result,
            Instant processedAt
    );

    boolean recordFailure(
        long inboxId,
        int expectedAttemptCount,
        RetryDecision decision,
        Instant failedAt,
        String lastError
);
}