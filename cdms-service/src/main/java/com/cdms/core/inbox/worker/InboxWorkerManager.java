
package com.cdms.core.inbox.worker;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;

import com.cdms.core.inbox.config.InboxWorkerProperties;

@Component
@ConditionalOnProperty(
        prefix = "cdms.inbox.worker",
        name = "enabled",
        havingValue = "true"
)
public class InboxWorkerManager
        implements SmartLifecycle {

    private static final Logger log =
            LoggerFactory.getLogger(
                    InboxWorkerManager.class
            );

    private final InboxWorker worker;

    private final InboxWorkerProperties properties;

    private final AtomicBoolean running =
            new AtomicBoolean(false);

    private final List<ScheduledFuture<?>> scheduledTasks =
            new ArrayList<>();

    private ScheduledThreadPoolExecutor executor;

    public InboxWorkerManager(
            InboxWorker worker,
            InboxWorkerProperties properties
    ) {

        this.worker = worker;
        this.properties = properties;
    }

    @Override
    public synchronized void start() {

        if (running.get()) {
            return;
        }

        if (executor != null
                && !executor.isTerminated()) {

            throw new IllegalStateException(
                    "Previous inbox worker pool "
                            + "has not terminated"
            );
        }

        executor = new ScheduledThreadPoolExecutor(
                properties.workerCount(),
                createThreadFactory()
        );

        executor.setRemoveOnCancelPolicy(true);

        executor.setContinueExistingPeriodicTasksAfterShutdownPolicy(
                false
        );

        executor.setExecuteExistingDelayedTasksAfterShutdownPolicy(
                false
        );

        running.set(true);

        try {

            for (int i = 0;
                 i < properties.workerCount();
                 i++) {

                int workerId = i + 1;

                ScheduledFuture<?> future =
                        executor.scheduleWithFixedDelay(
                                () -> executeCycle(workerId),

                                properties.initialDelay()
                                        .toMillis(),

                                properties.pollInterval()
                                        .toMillis(),

                                TimeUnit.MILLISECONDS
                        );

                scheduledTasks.add(future);
            }

        } catch (RuntimeException exception) {

            stop();

            throw exception;
        }

        log.info(
                "Inbox workers started: workers={}, "
                        + "pollInterval={}, "
                        + "maxEventsPerCycle={}",

                properties.workerCount(),
                properties.pollInterval(),
                properties.maxEventsPerCycle()
        );
    }

    private void executeCycle(int workerId) {

        if (!running.get()) {

            return;
        }

        try {

            var result = worker.runCycle(
                    () -> !running.get()
            );

            if (result.processedEvents() > 0
                    || result.failureOccurred()) {

                log.info(
                        "Inbox worker cycle completed: "
                                + "workerId={}, "
                                + "processed={}, "
                                + "outcomes={}, "
                                + "failureOccurred={}, "
                                + "durationMs={}",

                        workerId,
                        result.processedEvents(),
                        result.outcomes(),
                        result.failureOccurred(),
                        result.durationMs()
                );
            }

        } catch (RuntimeException exception) {

            // An uncaught runtime exception would suppress
            // future executions of this periodic task.

            log.error(
                    "Unexpected inbox worker cycle failure: "
                            + "workerId={}",

                    workerId,
                    exception
            );
        }
    }

    @Override
    public synchronized void stop() {

        running.set(false);

        if (executor == null) {

            return;
        }

        log.info("Stopping inbox workers");

        for (ScheduledFuture<?> task : scheduledTasks) {

            // Do not interrupt a transaction that is
            // currently processing an event.
            task.cancel(false);
        }

        scheduledTasks.clear();

        executor.shutdown();

        try {

            boolean terminated =
                    executor.awaitTermination(
                            properties.shutdownTimeout()
                                    .toMillis(),
                            TimeUnit.MILLISECONDS
                    );

            if (!terminated) {

                log.warn(
                        "Inbox workers exceeded graceful "
                                + "shutdown timeout; "
                                + "requesting interruption"
                );

                executor.shutdownNow();

                if (!executor.awaitTermination(
                        5,
                        TimeUnit.SECONDS
                )) {

                    log.error(
                            "Some inbox worker threads "
                                    + "did not terminate"
                    );
                }
            }

        } catch (InterruptedException exception) {

            executor.shutdownNow();

            Thread.currentThread().interrupt();
        }

        log.info(
                "Inbox worker shutdown completed: "
                        + "terminated={}",

                executor.isTerminated()
        );
    }

    @Override
    public void stop(Runnable callback) {

        try {

            stop();

        } finally {

            callback.run();
        }
    }

    @Override
    public boolean isRunning() {

        return running.get();
    }

    @Override
    public boolean isAutoStartup() {

        return true;
    }

    @Override
    public int getPhase() {

        // Start late and stop early during
        // Spring application lifecycle.
        return Integer.MAX_VALUE;
    }

    private ThreadFactory createThreadFactory() {

        var counter = new AtomicInteger();

        return task -> {

            Thread thread = new Thread(
                    task,

                    "cdms-inbox-worker-"
                            + counter.incrementAndGet()
            );

            thread.setDaemon(false);

            return thread;
        };
    }
}
