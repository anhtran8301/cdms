package com.cdms.core.inbox.retry;

import java.util.Optional;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Test;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import org.springframework.dao.CannotAcquireLockException;

import com.cdms.core.inbox.application.InboxProcessingCoordinator;
import com.cdms.core.inbox.application.InboxProcessingService;
import com.cdms.core.inbox.domain.InboxEvent;

class InboxProcessingCoordinatorTest {

    private final InboxProcessingService processor =
            mock(InboxProcessingService.class);

    private final InboxFailureService failures =
            mock(InboxFailureService.class);

    private final InboxProcessingCoordinator coordinator =
            new InboxProcessingCoordinator(
                    processor,
                    failures
            );

    @Test
    void shouldReturnEmptyWithoutRecordingFailure() {

        when(processor.processNext(any()))
                .thenReturn(Optional.empty());

        assertTrue(coordinator.processNext().isEmpty());

        verifyNoInteractions(failures);
    }

    @Test
    void shouldRecordFailureForClaimedEvent() {

        var event = mock(InboxEvent.class);

        var exception =
                new CannotAcquireLockException("Lock timeout");

        when(processor.processNext(any()))
                .thenAnswer(invocation -> {

                    Consumer<InboxEvent> callback =
                            invocation.getArgument(0);

                    callback.accept(event);

                    throw exception;
                });

        assertSame(
                exception,
                assertThrows(
                        CannotAcquireLockException.class,
                        coordinator::processNext
                )
        );

        verify(failures).recordFailure(event, exception);
    }

    @Test
    void shouldNotRecordFailureWhenClaimFails() {

        var exception = new IllegalStateException(
                "Unable to claim"
        );

        when(processor.processNext(any()))
                .thenThrow(exception);

        assertThrows(
                IllegalStateException.class,
                coordinator::processNext
        );

        verifyNoInteractions(failures);
    }

    @Test
    void shouldPreserveOriginalProcessingException() {

        var event = mock(InboxEvent.class);

        var original =
                new CannotAcquireLockException("Lock timeout");

        var secondary =
                new IllegalStateException("Retry persistence failed");

        when(processor.processNext(any()))
                .thenAnswer(invocation -> {

                    Consumer<InboxEvent> callback =
                            invocation.getArgument(0);

                    callback.accept(event);

                    throw original;
                });

        when(failures.recordFailure(event, original))
                .thenThrow(secondary);

        var thrown = assertThrows(
                CannotAcquireLockException.class,
                coordinator::processNext
        );

        assertSame(original, thrown);

        assertArrayEquals(
                new Throwable[]{secondary},
                thrown.getSuppressed()
        );
    }
}