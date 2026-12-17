package com.cdms.core.inbox.application;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Test;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.cdms.contract.product.ProductDto;
import com.cdms.core.change.application.ProductProcessingService;
import com.cdms.core.change.domain.IngestionSource;
import com.cdms.core.change.domain.ProcessingOutcome;
import com.cdms.core.change.domain.ProcessingResult;
import com.cdms.core.inbox.domain.InboxEvent;
import com.cdms.core.inbox.domain.InboxStatus;
import com.cdms.core.inbox.persistence.InboxRepository;

class InboxProcessingServiceTest {

    private static final Instant NOW =
            Instant.parse("2026-12-15T08:00:00Z");

    private final InboxRepository repository =
            mock(InboxRepository.class);

    private final ProductProcessingService processor =
            mock(ProductProcessingService.class);

    private final InboxProcessingService service =
            new InboxProcessingService(
                    repository,
                    processor,
                    Clock.fixed(NOW, ZoneOffset.UTC)
            );

    @Test
    void shouldReturnEmptyWhenNoEventAvailable() {

        when(repository.claimNext())
                .thenReturn(Optional.empty());

        assertTrue(service.processNext().isEmpty());

        verifyNoInteractions(processor);

        verify(repository).claimNext();
        verifyNoMoreInteractions(repository);
    }

    @Test
    void shouldProcessAndCompleteClaimedEvent() {

        var event = event();

        var outcome = outcome(ProcessingResult.NEW);

        when(repository.claimNext())
                .thenReturn(Optional.of(event));

        when(processor.process(event.toProductEvent()))
                .thenReturn(outcome);

        var result = service.processNext().orElseThrow();

        assertEquals(event.id(), result.inboxId());
        assertEquals(outcome, result.outcome());

        verify(repository).markProcessing(event.id());

        verify(repository).markCompleted(
                event.id(),
                ProcessingResult.NEW,
                NOW
        );
    }

    @Test
    void shouldExecuteOperationsInCorrectOrder() {

        var event = event();

        when(repository.claimNext())
                .thenReturn(Optional.of(event));

        when(processor.process(any()))
                .thenReturn(outcome(ProcessingResult.NEW));

        service.processNext();

        var order = inOrder(repository, processor);

        order.verify(repository).claimNext();

        order.verify(repository)
                .markProcessing(event.id());

        order.verify(processor)
                .process(event.toProductEvent());

        order.verify(repository).markCompleted(
                event.id(),
                ProcessingResult.NEW,
                NOW
        );
    }

    @Test
    void shouldCompleteDuplicateEvent() {

        var event = event();

        when(repository.claimNext())
                .thenReturn(Optional.of(event));

        when(processor.process(any()))
                .thenReturn(
                        outcome(ProcessingResult.DUPLICATE)
                );

        service.processNext();

        verify(repository).markCompleted(
                event.id(),
                ProcessingResult.DUPLICATE,
                NOW
        );
    }

    @Test
    void shouldCompleteConflictEventWithoutRetry() {

        var event = event();

        when(repository.claimNext())
                .thenReturn(Optional.of(event));

        when(processor.process(any()))
                .thenReturn(
                        outcome(ProcessingResult.CONFLICT)
                );

        service.processNext();

        verify(repository).markCompleted(
                event.id(),
                ProcessingResult.CONFLICT,
                NOW
        );
    }

    @Test
    void shouldNotCompleteEventWhenProcessingFails() {

        when(repository.claimNext())
                .thenReturn(Optional.of(event()));

        when(processor.process(any()))
                .thenThrow(
                        new IllegalStateException(
                                "Processing failed"
                        )
                );

        assertThrows(
                IllegalStateException.class,
                service::processNext
        );

        verify(repository, never())
                .markCompleted(anyLong(), any(), any());
    }

    @Test
    void shouldPropagateCompletionFailure() {

        var event = event();

        when(repository.claimNext())
                .thenReturn(Optional.of(event));

        when(processor.process(any()))
                .thenReturn(outcome(ProcessingResult.NEW));

        doThrow(new IllegalStateException(
                "Completion failed"
        )).when(repository).markCompleted(
                event.id(),
                ProcessingResult.NEW,
                NOW
        );

        assertThrows(
                IllegalStateException.class,
                service::processNext
        );
    }

    @Test
    void shouldNotProcessWhenClaimFails() {

        when(repository.claimNext())
                .thenThrow(
                        new IllegalStateException(
                                "Claim failed"
                        )
                );

        assertThrows(
                IllegalStateException.class,
                service::processNext
        );

        verifyNoInteractions(processor);

        verify(repository, never())
                .markProcessing(anyLong());
    }

    private ProcessingOutcome outcome(
            ProcessingResult result
    ) {

        Long previousVersion =
                result == ProcessingResult.NEW
                        ? null : 1L;

        return new ProcessingOutcome(
                1,
                1L,
                previousVersion,
                1L,
                result
        );
    }

    private InboxEvent event() {

        return new InboxEvent(
                101L,
                1,
                1L,
                IngestionSource.WEBHOOK,
                "a".repeat(64),
                new ProductDto(
                        1,
                        "SKU-1",
                        "PARTNER-1",
                        "Test Product",
                        "Single",
                        true,
                        false,
                        "Green",
                        null,
                        null,
                        true,
                        List.of("PCS"),
                        List.of()
                ),
                NOW,
                InboxStatus.PENDING,
                null,
                0,
                NOW,
                null,
                NOW,
                null
        );
    }
}