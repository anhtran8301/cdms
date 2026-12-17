package com.cdms.core.inbox.retry;

import java.time.Clock;
import java.time.Instant;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.cdms.core.inbox.domain.InboxEvent;
import com.cdms.core.inbox.persistence.InboxRepository;

@Service
public class InboxFailureService {

    private static final Logger log =
            LoggerFactory.getLogger(InboxFailureService.class);

    private final InboxRepository repository;
    private final RetryPolicy retryPolicy;
    private final RetryExceptionClassifier classifier;
    private final Clock clock;

    public InboxFailureService(
            InboxRepository repository,
            RetryPolicy retryPolicy,
            RetryExceptionClassifier classifier,
            Clock clock
    ) {

        this.repository = repository;
        this.retryPolicy = retryPolicy;
        this.classifier = classifier;
        this.clock = clock;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean recordFailure(
            InboxEvent event,
            RuntimeException failure
    ) {

        boolean retryable = classifier.isRetryable(failure);

        var decision = retryPolicy.decide(
                event.attemptCount(),
                retryable
        );

        boolean updated = repository.recordFailure(
                event.id(),
                event.attemptCount(),
                event.nextRetryAt(),
                decision,
                Instant.now(clock),
                failure.getClass().getSimpleName()
        );

        if (updated) {

            log.warn(
                    "Inbox failure recorded: inboxId={}, "
                            + "status={}, attempts={}, delay={}, type={}",
                    event.id(),
                    decision.status(),
                    decision.attemptCount(),
                    decision.delay(),
                    failure.getClass().getSimpleName()
            );

        } else {

            log.debug(
                    "Skipped outdated failure metadata: inboxId={}",
                    event.id()
            );
        }

        return updated;
    }
}