package com.cdms.core.inbox.application;

import com.cdms.core.inbox.domain.InboxEvent;
import com.cdms.core.inbox.domain.InboxProcessingResult;
import com.cdms.core.inbox.retry.InboxFailureService;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

@Service
public class InboxProcessingCoordinator {

    private final InboxProcessingService processingService;

    private final InboxFailureService failureService;

    public InboxProcessingCoordinator(
            InboxProcessingService processingService,
            InboxFailureService failureService
    ) {

        this.processingService = processingService;
        this.failureService = failureService;
    }

    @Transactional(propagation = Propagation.NEVER)
    public Optional<InboxProcessingResult> processNext() {

        var claimed = new AtomicReference<InboxEvent>();

        try {

            return processingService.processNext(
                    claimed::set
            );

        } catch (RuntimeException processingFailure) {

            var event = claimed.get();

            if (event != null) {

                try {

                    failureService.recordFailure(
                            event,
                            processingFailure
                    );

                } catch (RuntimeException persistenceFailure) {

                    processingFailure.addSuppressed(
                            persistenceFailure
                    );
                }
            }

            throw processingFailure;
        }
    }
}