package com.cdms.core.ingestion.scheduler;

import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Test;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cdms.core.change.domain.ProcessingResult;

class InventoryPollingSchedulerTest {

    private final InventoryPollingService service =
            mock(InventoryPollingService.class);

    private final InventoryPollingScheduler scheduler =
            new InventoryPollingScheduler(service);

    private final PollingSummary summary =
            new PollingSummary(
                    1,
                    1,
                    Map.of(ProcessingResult.NEW, 1L),
                    10
            );

    @Test
    void shouldExecutePolling() {

        when(service.poll()).thenReturn(summary);

        scheduler.run();

        verify(service).poll();
    }

    @Test
    void shouldAllowNextRunAfterFailure() {

        when(service.poll())
                .thenThrow(
                        new IllegalStateException(
                                "Temporary failure"
                        )
                )
                .thenReturn(summary);

        assertDoesNotThrow(scheduler::run);

        assertDoesNotThrow(scheduler::run);

        verify(service, times(2)).poll();
    }

    @Test
    void shouldPreventOverlappingRuns()
            throws Exception {

        var started = new CountDownLatch(1);

        var release = new CountDownLatch(1);

        when(service.poll()).thenAnswer(invocation -> {

            started.countDown();

            if (!release.await(
                    5,
                    TimeUnit.SECONDS
            )) {

                throw new IllegalStateException(
                        "Test synchronization timeout"
                );
            }

            return summary;
        });

        var executor =
                Executors.newSingleThreadExecutor();

        try {

            var firstRun =
                    executor.submit(scheduler::run);

            assertTrue(
                    started.await(
                            5,
                            TimeUnit.SECONDS
                    )
            );

            scheduler.run();

            verify(service, times(1)).poll();

            release.countDown();

            firstRun.get(
                    5,
                    TimeUnit.SECONDS
            );

            scheduler.run();

            verify(service, times(2)).poll();

        } finally {

            release.countDown();

            executor.shutdownNow();
        }
    }
}