
package com.cdms.core.inbox.worker;

import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Test;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.cdms.core.change.domain.ProcessingOutcome;
import com.cdms.core.change.domain.ProcessingResult;
import com.cdms.core.inbox.application.InboxProcessingCoordinator;
import com.cdms.core.inbox.config.InboxWorkerProperties;
import com.cdms.core.inbox.domain.InboxProcessingResult;

class InboxWorkerTest {

    private final InboxProcessingCoordinator processingService =
            mock(InboxProcessingCoordinator.class);

    private final InboxWorkerProperties properties =
            new InboxWorkerProperties(
                    false,
                    4,
                    Duration.ZERO,
                    Duration.ofSeconds(1),
                    3,
                    Duration.ofSeconds(30)
            );

    private final InboxWorker worker =
            new InboxWorker(
                    processingService,
                    properties
            );

    @Test
    void shouldReturnEmptyCycleWhenNoEventsAvailable() {

        when(processingService.processNext())
                .thenReturn(Optional.empty());

        var result = worker.runCycle(() -> false);

        assertEquals(0, result.processedEvents());
        assertTrue(result.outcomes().isEmpty());
        assertFalse(result.failureOccurred());

        verify(processingService).processNext();
    }

    @Test
    void shouldStopWhenQueueBecomesEmpty() {

        when(processingService.processNext())
                .thenReturn(
                        processed(1, ProcessingResult.NEW)
                )
                .thenReturn(Optional.empty());

        var result = worker.runCycle(() -> false);

        assertEquals(1, result.processedEvents());

        assertEquals(
                1L,
                result.count(ProcessingResult.NEW)
        );

        verify(processingService, times(2))
                .processNext();
    }

    @Test
    void shouldRespectMaximumEventsPerCycle() {

        when(processingService.processNext())
                .thenReturn(
                        processed(1, ProcessingResult.NEW),
                        processed(2, ProcessingResult.NEW),
                        processed(3, ProcessingResult.NEW)
                );

        var result = worker.runCycle(() -> false);

        assertEquals(3, result.processedEvents());

        verify(processingService, times(3))
                .processNext();
    }

    @Test
    void shouldAggregateDifferentProcessingOutcomes() {

        when(processingService.processNext())
                .thenReturn(
                        processed(1, ProcessingResult.NEW),
                        processed(2, ProcessingResult.UPDATED),
                        processed(3, ProcessingResult.STALE)
                );

        var result = worker.runCycle(() -> false);

        assertEquals(3, result.processedEvents());

        assertEquals(
                1L,
                result.count(ProcessingResult.NEW)
        );

        assertEquals(
                1L,
                result.count(ProcessingResult.UPDATED)
        );

        assertEquals(
                1L,
                result.count(ProcessingResult.STALE)
        );

        assertFalse(result.failureOccurred());
    }

    @Test
    void shouldEndCycleAfterProcessingFailure() {

        when(processingService.processNext())
                .thenReturn(
                        processed(1, ProcessingResult.NEW)
                )
                .thenThrow(
                        new IllegalStateException(
                                "Simulated database failure"
                        )
                );

        var result = worker.runCycle(() -> false);

        assertEquals(1, result.processedEvents());
        assertTrue(result.failureOccurred());

        verify(processingService, times(2))
                .processNext();
    }

    @Test
    void shouldAllowAnotherCycleAfterFailure() {

        when(processingService.processNext())
                .thenThrow(
                        new IllegalStateException(
                                "Temporary failure"
                        )
                )
                .thenReturn(
                        processed(1, ProcessingResult.NEW)
                )
                .thenReturn(Optional.empty());

        var failed = worker.runCycle(() -> false);

        assertTrue(failed.failureOccurred());
        assertEquals(0, failed.processedEvents());

        var recovered = worker.runCycle(() -> false);

        assertFalse(recovered.failureOccurred());
        assertEquals(1, recovered.processedEvents());
    }

    @Test
    void shouldNotClaimWhenShutdownAlreadyRequested() {

        var result = worker.runCycle(() -> true);

        assertEquals(0, result.processedEvents());

        verifyNoInteractions(processingService);
    }

    @Test
    void shouldStopClaimingAfterCurrentEventCompletes() {

        var stopRequested = new AtomicBoolean(false);

        when(processingService.processNext())
                .thenAnswer(invocation -> {

                    stopRequested.set(true);

                    return processed(
                            1,
                            ProcessingResult.NEW
                    );
                });

        var result = worker.runCycle(
                stopRequested::get
        );

        assertEquals(1, result.processedEvents());

        verify(processingService).processNext();
    }

    @Test
    void shouldNotClaimWhenThreadIsInterrupted() {

        try {

            Thread.currentThread().interrupt();

            var result = worker.runCycle(() -> false);

            assertEquals(
                    0,
                    result.processedEvents()
            );

            verifyNoInteractions(processingService);

            assertTrue(
                    Thread.currentThread().isInterrupted()
            );

        } finally {

            // Clear interrupt flag on the JUnit thread.
            Thread.interrupted();
        }
    }

    private Optional<InboxProcessingResult> processed(
            long inboxId,
            ProcessingResult result
    ) {

        return Optional.of(
                new InboxProcessingResult(
                        inboxId,
                        new ProcessingOutcome(
                                1,
                                1L,
                                result == ProcessingResult.NEW
                                        ? null : 1L,
                                1L,
                                result
                        )
                )
        );
    }
}
