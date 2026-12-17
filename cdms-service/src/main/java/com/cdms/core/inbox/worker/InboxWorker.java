package com.cdms.core.inbox.worker;

import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import com.cdms.core.change.domain.ProcessingResult;
import com.cdms.core.inbox.application.InboxProcessingCoordinator;
import com.cdms.core.inbox.config.InboxWorkerProperties;
@Component
public class InboxWorker {

    private static final Logger log =
            LoggerFactory.getLogger(InboxWorker.class);

    private final InboxWorkerProperties properties;

    private final InboxProcessingCoordinator processingService;

    public InboxWorker(
            InboxProcessingCoordinator processingService,
            InboxWorkerProperties properties
    ) {

        this.processingService = processingService;
        this.properties = properties;
    }

    public InboxWorkerCycleResult runCycle(
            BooleanSupplier stopRequested
    ) {

        Objects.requireNonNull(stopRequested);

        long startedAt = System.nanoTime();

        int processed = 0;

        boolean failureOccurred = false;

        Map<ProcessingResult, Long> outcomes =
                new EnumMap<>(ProcessingResult.class);

        for (int i = 0;
             i < properties.maxEventsPerCycle();
             i++) {

            if (stopRequested.getAsBoolean()
                    || Thread.currentThread()
                            .isInterrupted()) {

                break;
            }

            try {

                var result =
                        processingService.processNext();

                if (result.isEmpty()) {

                    break;
                }

                var completed = result.get();

                ProcessingResult outcome =
                        completed.outcome().result();

                outcomes.merge(
                        outcome,
                        1L,
                        Long::sum
                );

                processed++;

            } catch (RuntimeException exception) {

                failureOccurred = true;

                log.warn(
                        "Inbox processing cycle interrupted "
                                + "by event processing failure",
                        exception
                );

                // End this cycle instead of immediately
                // retrying the same failed event.
                break;
            }
        }

        long durationMs =
                TimeUnit.NANOSECONDS.toMillis(
                        System.nanoTime() - startedAt
                );

        return new InboxWorkerCycleResult(
                processed,
                outcomes,
                failureOccurred,
                durationMs
        );
    }
}