package com.cdms.core.ingestion.scheduler;

import java.time.Clock;
import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import org.springframework.stereotype.Service;

import com.cdms.contract.product.VersionedProductDto;
import com.cdms.core.change.application.ProductProcessingService;
import com.cdms.core.change.domain.IngestionSource;
import com.cdms.core.change.domain.ProcessingResult;
import com.cdms.core.change.domain.ProductEvent;
import com.cdms.core.ingestion.inventory.InventoryClient;
import com.cdms.core.ingestion.inventory.InventoryClientException;
import com.cdms.core.ingestion.inventory.InventoryClientProperties;

@Service
public class InventoryPollingService {

    private final InventoryClient inventoryClient;

    private final ProductProcessingService processingService;

    private final InventoryClientProperties inventoryProperties;

    private final InventoryPollingProperties pollingProperties;

    private final Clock clock;

    public InventoryPollingService(
            InventoryClient inventoryClient,
            ProductProcessingService processingService,
            InventoryClientProperties inventoryProperties,
            InventoryPollingProperties pollingProperties,
            Clock clock
    ) {

        this.inventoryClient = inventoryClient;
        this.processingService = processingService;
        this.inventoryProperties = inventoryProperties;
        this.pollingProperties = pollingProperties;
        this.clock = clock;
    }

    public PollingSummary poll() {

        long startedAt = System.nanoTime();

        int pageSize =
                inventoryProperties.pageSize();

        int maxPages =
                pollingProperties.maxPages();

        int pagesFetched = 0;

        long productsProcessed = 0;

        Map<ProcessingResult, Long> results =
                new EnumMap<>(ProcessingResult.class);

        for (int pageIndex = 0;
             pageIndex < maxPages;
             pageIndex++) {

            // Step 1: Fetch current page
            List<VersionedProductDto> products =
                    inventoryClient.fetchProducts(
                            pageIndex,
                            pageSize
                    );

            pagesFetched++;

            // Step 2: Validate page response
            if (products.size() > pageSize) {

                throw new InventoryClientException(
                        "Inventory returned more products "
                                + "than requested page size"
                );
            }

            // Step 3: Process each product
            for (VersionedProductDto product : products) {

                ProductEvent event =
                        new ProductEvent(
                                IngestionSource.SCHEDULER,
                                product,
                                Instant.now(clock)
                        );

                var outcome =
                        processingService.process(event);

                results.merge(
                        outcome.result(),
                        1L,
                        Long::sum
                );

                productsProcessed++;
            }

            // Step 4: Stop when reaching the last page
            if (products.size() < pageSize) {

                return new PollingSummary(
                        pagesFetched,
                        productsProcessed,
                        results,
                        elapsedMs(startedAt)
                );
            }
        }

        throw new InventoryClientException(
                "Polling exceeded maximum page limit: "
                        + maxPages
                        + ", processed products: "
                        + productsProcessed
        );
    }

    private long elapsedMs(long startedAt) {

        return TimeUnit.NANOSECONDS.toMillis(
                System.nanoTime() - startedAt
        );
    }
}