package com.cdms.core.inbox.application;

import java.time.Clock;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.cdms.core.change.application.ProductProcessingService;
import com.cdms.core.inbox.domain.InboxEvent;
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

    @Transactional(isolation = Isolation.READ_COMMITTED)
public Optional<InboxProcessingResult> processNext() {

    return processNext(event -> {});
}

@Transactional(isolation = Isolation.READ_COMMITTED)
public Optional<InboxProcessingResult> processNext(
        Consumer<InboxEvent> onClaimed
) {

    Objects.requireNonNull(onClaimed);

    var claimed = inboxRepository.claimNext();

    if (claimed.isEmpty()) {
        return Optional.empty();
    }

    var event = claimed.get();

    onClaimed.accept(event);

    inboxRepository.markProcessing(event.id());

    var outcome = processingService.process(
            event.toProductEvent()
    );

    inboxRepository.markCompleted(
            event.id(),
            outcome.result(),
            Instant.now(clock)
    );

    return Optional.of(
            new InboxProcessingResult(
                    event.id(),
                    outcome
            )
    );
}
}