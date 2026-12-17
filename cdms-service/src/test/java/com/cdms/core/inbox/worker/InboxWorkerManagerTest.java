
package com.cdms.core.inbox.worker;

import java.time.Duration;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

import org.junit.jupiter.api.AfterEach;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Test;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cdms.core.inbox.config.InboxWorkerProperties;

class InboxWorkerManagerTest {

    private final InboxWorker worker =
            mock(InboxWorker.class);

    private InboxWorkerManager manager;

    @AfterEach
    void tearDown() {

        if (manager != null) {
            manager.stop();
        }
    }

    @Test
    void shouldStartConfiguredNumberOfWorkers()
            throws Exception {

        int workerCount = 4;

        var entered = new CountDownLatch(workerCount);

        var release = new CountDownLatch(1);

        Set<String> threadNames =
                ConcurrentHashMap.newKeySet();

        when(worker.runCycle(any()))
                .thenAnswer(invocation -> {

                    threadNames.add(
                            Thread.currentThread().getName()
                    );

                    entered.countDown();

                    try {

                        release.await(
                                10, TimeUnit.SECONDS
                        );

                    } catch (InterruptedException exception) {

                        Thread.currentThread().interrupt();
                    }

                    return emptyResult();
                });

        manager = createManager(workerCount);

        try {

            manager.start();

            assertTrue(
                    entered.await(
                            5, TimeUnit.SECONDS
                    )
            );

            assertEquals(4, threadNames.size());

            assertTrue(
                    threadNames.stream().allMatch(
                            name -> name.startsWith(
                                    "cdms-inbox-worker-"
                            )
                    )
            );

            assertTrue(manager.isRunning());

        } finally {

            release.countDown();
        }
    }

    @Test
    void shouldContinueSchedulingAfterUnexpectedException()
            throws Exception {

        var calledAgain = new CountDownLatch(1);

        var calls = new AtomicInteger();

        when(worker.runCycle(any()))
                .thenAnswer(invocation -> {

                    if (calls.incrementAndGet() == 1) {

                        throw new IllegalStateException(
                                "Unexpected cycle failure"
                        );
                    }

                    calledAgain.countDown();

                    return emptyResult();
                });

        manager = createManager(1);

        manager.start();

        assertTrue(
                calledAgain.await(
                        5, TimeUnit.SECONDS
                )
        );

        assertTrue(calls.get() >= 2);
        assertTrue(manager.isRunning());
    }

    @Test
    void shouldNotStartAnotherPoolWhenAlreadyRunning()
            throws Exception {

        var entered = new CountDownLatch(1);

        var release = new CountDownLatch(1);

        when(worker.runCycle(any()))
                .thenAnswer(invocation -> {

                    entered.countDown();

                    try {

                        release.await(
                                10, TimeUnit.SECONDS
                        );

                    } catch (InterruptedException exception) {

                        Thread.currentThread().interrupt();
                    }

                    return emptyResult();
                });

        manager = createManager(1);

        try {

            manager.start();

            assertTrue(
                    entered.await(
                            5, TimeUnit.SECONDS
                    )
            );

            manager.start();

            verify(worker, times(1))
                    .runCycle(any());

            assertTrue(manager.isRunning());

        } finally {

            release.countDown();
        }
    }

    @Test
    void shouldStopSchedulingAfterShutdown()
            throws Exception {

        var entered = new CountDownLatch(1);

        when(worker.runCycle(any()))
                .thenAnswer(invocation -> {

                    entered.countDown();

                    return emptyResult();
                });

        manager = createManager(1);

        manager.start();

        assertTrue(
                entered.await(
                        5, TimeUnit.SECONDS
                )
        );

        manager.stop();

        assertFalse(manager.isRunning());

        int callsAfterStop =
                mockingDetails(worker)
                        .getInvocations()
                        .size();

        Thread.sleep(100);

        assertEquals(
                callsAfterStop,

                mockingDetails(worker)
                        .getInvocations()
                        .size()
        );
    }

    @Test
    void shouldWaitForActiveWorkerDuringGracefulShutdown()
            throws Exception {

        var entered = new CountDownLatch(1);

        var release = new CountDownLatch(1);

        var completed = new CountDownLatch(1);

        var stopSignalObserved =
                new CountDownLatch(1);

        var stopSignalReference =
                new AtomicReference<BooleanSupplier>();

        when(worker.runCycle(any()))
                .thenAnswer(invocation -> {

                    BooleanSupplier stopSignal =
                            invocation.getArgument(0);

                    stopSignalReference.set(stopSignal);

                    entered.countDown();

                    try {

                        while (!stopSignal.getAsBoolean()) {

                            Thread.sleep(5);
                        }

                        stopSignalObserved.countDown();

                        release.await(
                                10, TimeUnit.SECONDS
                        );

                    } finally {

                        completed.countDown();
                    }

                    return emptyResult();
                });

        manager = createManager(1);

        var stopper =
                Executors.newSingleThreadExecutor();

        try {

            manager.start();

            assertTrue(
                    entered.await(
                            5, TimeUnit.SECONDS
                    )
            );

            var stopFuture = stopper.submit(
                    () -> manager.stop()
            );

            assertTrue(
                    stopSignalObserved.await(
                            5, TimeUnit.SECONDS
                    )
            );

            assertTrue(
                    stopSignalReference.get()
                            .getAsBoolean()
            );

            assertFalse(stopFuture.isDone());

            release.countDown();

            stopFuture.get(
                    5, TimeUnit.SECONDS
            );

            assertEquals(
                    0,
                    completed.getCount()
            );

            assertFalse(manager.isRunning());

        } finally {

            release.countDown();

            stopper.shutdownNow();

            assertTrue(
                    stopper.awaitTermination(
                            5, TimeUnit.SECONDS
                    )
            );
        }
    }

    private InboxWorkerManager createManager(
            int workerCount
    ) {

        return new InboxWorkerManager(
                worker,

                new InboxWorkerProperties(
                        true,
                        workerCount,
                        Duration.ZERO,
                        Duration.ofMillis(20),
                        25,
                        Duration.ofSeconds(10)
                )
        );
    }

    private InboxWorkerCycleResult emptyResult() {

        return new InboxWorkerCycleResult(
                0,
                Map.of(),
                false,
                0
        );
    }
}
