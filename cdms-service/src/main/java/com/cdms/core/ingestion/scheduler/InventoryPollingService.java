package com.cdms.core.ingestion.scheduler;

import java.time.Clock;
import java.time.Instant;
import java.util.concurrent.TimeUnit;

import org.springframework.stereotype.Service;

import com.cdms.core.change.domain.IngestionSource;
import com.cdms.core.change.domain.ProductEvent;
import com.cdms.core.inbox.application.InboxSubmissionService;
import com.cdms.core.ingestion.inventory.InventoryClient;
import com.cdms.core.ingestion.inventory.InventoryClientException;
import com.cdms.core.ingestion.inventory.InventoryClientProperties;

@Service
public class InventoryPollingService {

    private final InventoryClient inventoryClient;

    private final InboxSubmissionService submissionService;

    private final InventoryClientProperties inventoryProperties;

    private final InventoryPollingProperties pollingProperties;

    private final Clock clock;

    public InventoryPollingService(
            InventoryClient inventoryClient,
            InboxSubmissionService submissionService,
            InventoryClientProperties inventoryProperties,
            InventoryPollingProperties pollingProperties,
            Clock clock
    ) {

        this.inventoryClient = inventoryClient;
        this.submissionService = submissionService;
        this.inventoryProperties = inventoryProperties;
        this.pollingProperties = pollingProperties;
        this.clock = clock;
    }

    public PollingSummary poll() {

        long startedAt = System.nanoTime();

        int pagesFetched = 0;

        long productsFetched = 0;
        long newlyAccepted = 0;
        long duplicateSubmissions = 0;

        int pageSize = inventoryProperties.pageSize();

        for (int pageIndex = 0;
             pageIndex < pollingProperties.maxPages();
             pageIndex++) {

            var products = inventoryClient.fetchProducts(
                    pageIndex,
                    pageSize
            );

            pagesFetched++;

            if (products.size() > pageSize) {

                throw new InventoryClientException(
                        "Inventory returned more products "
                                + "than requested page size"
                );
            }

            for (var product : products) {

                var event = new ProductEvent(
                        IngestionSource.SCHEDULER,
                        product,
                        Instant.now(clock)
                );

                var submission =
                        submissionService.submit(event);

                productsFetched++;

                if (submission.newlyAccepted()) {

                    newlyAccepted++;

                } else {

                    duplicateSubmissions++;
                }
            }

            // A short page indicates the end of pagination.
            if (products.size() < pageSize) {

                return new PollingSummary(
                        pagesFetched,
                        productsFetched,
                        newlyAccepted,
                        duplicateSubmissions,
                        elapsedMillis(startedAt)
                );
            }
        }

        throw new IllegalStateException(
                "Maximum inventory polling pages reached: "
                        + pollingProperties.maxPages()
        );
    }

    private long elapsedMillis(long startedAt) {

        return TimeUnit.NANOSECONDS.toMillis(
                System.nanoTime() - startedAt
        );
    }
}