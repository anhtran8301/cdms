package com.cdms.core.inbox.application;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.cdms.core.change.application.ProductProcessingService;
import com.cdms.core.inbox.domain.InboxProcessingResult;
import com.cdms.core.inbox.persistence.InboxRepository;

@Service
public class InboxProcessingService {

    private final InboxRepository inboxRepository;

    private final ProductProcessingService processingService;

    private final Clock clock;

    public InboxProcessingService(
            InboxRepository inboxRepository,
            ProductProcessingService processingService,
            Clock clock
    ) {

        this.inboxRepository = inboxRepository;
        this.processingService = processingService;
        this.clock = clock;
    }

    @Transactional(
            isolation = Isolation.READ_COMMITTED
    )
    public Optional<InboxProcessingResult> processNext() {

        // Step 1: Claim and lock one available event.
        var claimed = inboxRepository.claimNext();

        if (claimed.isEmpty()) {

            return Optional.empty();
        }

        var event = claimed.get();

        // Step 2: Mark PROCESSING inside this transaction.
        inboxRepository.markProcessing(
                event.id()
        );

        // Step 3: Reuse the existing business processor.
        var outcome = processingService.process(
                event.toProductEvent()
        );

        // Step 4: Persist completion atomically.
        inboxRepository.markCompleted(
                event.id(),
                outcome.result(),
                Instant.now(clock)
        );

        // Step 5: Return processing result.
        return Optional.of(
                new InboxProcessingResult(
                        event.id(),
                        outcome
                )
        );
    }
}