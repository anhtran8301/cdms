package com.cdms.core.ingestion.scheduler;

import java.util.concurrent.atomic.AtomicBoolean;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.cdms.core.change.domain.ProcessingResult;

@Component
@ConditionalOnProperty(
        prefix = "cdms.polling",
        name = "enabled",
        havingValue = "true"
)
public class InventoryPollingScheduler {

    private static final Logger log =
            LoggerFactory.getLogger(
                    InventoryPollingScheduler.class
            );

    private final InventoryPollingService pollingService;

    private final AtomicBoolean running =
            new AtomicBoolean(false);

    public InventoryPollingScheduler(
            InventoryPollingService pollingService
    ) {

        this.pollingService = pollingService;
    }

    @Scheduled(
            fixedDelayString =
                    "${cdms.polling.fixed-delay:30s}",
            initialDelayString =
                    "${cdms.polling.initial-delay:5s}"
    )
    public void run() {
        
        if (!running.compareAndSet(false, true)) {

            log.warn(
                    "Inventory polling skipped: "
                            + "another run is active"
            );

            return;
        }

        try {

            log.info("Inventory polling started");

            PollingSummary summary =
                    pollingService.poll();

            log.info(
                    """
                    Inventory polling completed: \
                    pages={}, processed={}, new={}, \
                    updated={}, duplicate={}, stale={}, \
                    conflict={}, noChange={}, durationMs={}
                    """,
                    summary.pagesFetched(),
                    summary.productsProcessed(),
                    summary.count(ProcessingResult.NEW),
                    summary.count(ProcessingResult.UPDATED),
                    summary.count(ProcessingResult.DUPLICATE),
                    summary.count(ProcessingResult.STALE),
                    summary.count(ProcessingResult.CONFLICT),
                    summary.count(ProcessingResult.NO_CHANGE),
                    summary.durationMs()
            );

        } catch (RuntimeException exception) {

            log.error(
                    "Inventory polling failed. "
                            + "Will start again from page 0 "
                            + "on the next scheduled run",
                    exception
            );

        } finally {

            running.set(false);
        }
    }
}