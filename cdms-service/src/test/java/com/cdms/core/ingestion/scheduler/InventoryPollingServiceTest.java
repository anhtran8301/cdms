package com.cdms.core.ingestion.scheduler;

import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.cdms.contract.product.ProductDto;
import com.cdms.contract.product.VersionedProductDto;
import com.cdms.core.change.application.ProductProcessingService;
import com.cdms.core.change.domain.IngestionSource;
import com.cdms.core.change.domain.ProcessingOutcome;
import com.cdms.core.change.domain.ProcessingResult;
import com.cdms.core.change.domain.ProductEvent;
import com.cdms.core.ingestion.inventory.InventoryClient;
import com.cdms.core.ingestion.inventory.InventoryClientException;
import com.cdms.core.ingestion.inventory.InventoryClientProperties;

class InventoryPollingServiceTest {

    private static final Instant NOW =
            Instant.parse("2026-12-13T10:00:00Z");

    private final InventoryClient inventoryClient =
            mock(InventoryClient.class);

    private final ProductProcessingService processingService =
            mock(ProductProcessingService.class);

    private InventoryPollingService service;

    @BeforeEach
    void setUp() {

        var inventoryProperties =
                new InventoryClientProperties(
                        URI.create("http://localhost:8081"),
                        Duration.ofSeconds(2),
                        Duration.ofSeconds(5),
                        2
                );

        var pollingProperties =
                new InventoryPollingProperties(
                        false,
                        Duration.ofSeconds(30),
                        Duration.ofSeconds(5),
                        3
                );

        service = new InventoryPollingService(
                inventoryClient,
                processingService,
                inventoryProperties,
                pollingProperties,
                Clock.fixed(NOW, ZoneOffset.UTC)
        );

        when(processingService.process(any()))
                .thenAnswer(invocation -> {

                    ProductEvent event =
                            invocation.getArgument(0);

                    return new ProcessingOutcome(
                            event.productId(),
                            event.sourceVersion(),
                            null,
                            event.sourceVersion(),
                            ProcessingResult.NEW
                    );
                });
    }

    @Test
    void shouldProcessSingleShortPage() {

        when(inventoryClient.fetchProducts(0, 2))
                .thenReturn(List.of(product(1)));

        var summary = service.poll();

        assertEquals(1, summary.pagesFetched());
        assertEquals(1L, summary.productsProcessed());

        assertEquals(
                1L,
                summary.count(ProcessingResult.NEW)
        );

        verify(inventoryClient, never())
                .fetchProducts(1, 2);
    }

    @Test
    void shouldProcessMultiplePages() {

        when(inventoryClient.fetchProducts(0, 2))
                .thenReturn(List.of(
                        product(1),
                        product(2)
                ));

        when(inventoryClient.fetchProducts(1, 2))
                .thenReturn(List.of(product(3)));

        var summary = service.poll();

        assertEquals(2, summary.pagesFetched());
        assertEquals(3L, summary.productsProcessed());

        assertEquals(
                3L,
                summary.count(ProcessingResult.NEW)
        );

        verify(processingService, times(3))
                .process(any());

        verify(inventoryClient, never())
                .fetchProducts(2, 2);
    }

    @Test
    void shouldStopOnEmptyPage() {

        when(inventoryClient.fetchProducts(0, 2))
                .thenReturn(List.of());

        var summary = service.poll();

        assertEquals(1, summary.pagesFetched());
        assertEquals(0L, summary.productsProcessed());

        verifyNoInteractions(processingService);
    }

    @Test
    void shouldFetchEmptyPageAfterFullPage() {

        when(inventoryClient.fetchProducts(0, 2))
                .thenReturn(List.of(
                        product(1),
                        product(2)
                ));

        when(inventoryClient.fetchProducts(1, 2))
                .thenReturn(List.of());

        var summary = service.poll();

        assertEquals(2, summary.pagesFetched());
        assertEquals(2L, summary.productsProcessed());

        verify(inventoryClient)
                .fetchProducts(1, 2);
    }

    @Test
    void shouldCreateSchedulerProductEvents() {

        var product = product(1);

        when(inventoryClient.fetchProducts(0, 2))
                .thenReturn(List.of(product));

        service.poll();

        var captor = ArgumentCaptor.forClass(
                ProductEvent.class
        );

        verify(processingService)
                .process(captor.capture());

        var event = captor.getValue();

        assertEquals(
                IngestionSource.SCHEDULER,
                event.source()
        );

        assertEquals(product, event.data());
        assertEquals(NOW, event.receivedAt());
    }

    @Test
void shouldAggregateProcessingResults() {

    when(inventoryClient.fetchProducts(0, 2))
            .thenReturn(List.of(
                    product(1),
                    product(2)
            ));

    when(inventoryClient.fetchProducts(1, 2))
            .thenReturn(List.of(product(3)));

    doReturn(
            new ProcessingOutcome(
                    1, 1, null, 1,
                    ProcessingResult.NEW
            ),
            new ProcessingOutcome(
                    2, 2, 1L, 2,
                    ProcessingResult.UPDATED
            ),
            new ProcessingOutcome(
                    3, 1, 1L, 1,
                    ProcessingResult.DUPLICATE
            )
    ).when(processingService).process(any());

    var summary = service.poll();

    assertEquals(3L, summary.productsProcessed());

    assertEquals(
            1L,
            summary.count(ProcessingResult.NEW)
    );

    assertEquals(
            1L,
            summary.count(ProcessingResult.UPDATED)
    );

    assertEquals(
            1L,
            summary.count(ProcessingResult.DUPLICATE)
    );

    assertEquals(
            0L,
            summary.count(ProcessingResult.CONFLICT)
    );
}

    @Test
    void shouldPropagateInventoryFailure() {

        when(inventoryClient.fetchProducts(0, 2))
                .thenThrow(
                        new InventoryClientException(
                                "Inventory unavailable"
                        )
                );

        assertThrows(
                InventoryClientException.class,
                service::poll
        );

        verifyNoInteractions(processingService);
    }

    @Test
void shouldStopWhenProductProcessingFails() {

    when(inventoryClient.fetchProducts(0, 2))
            .thenReturn(List.of(
                    product(1),
                    product(2)
            ));

    doThrow(
            new IllegalStateException(
                    "Database unavailable"
            )
    ).when(processingService).process(any());

    assertThrows(
            IllegalStateException.class,
            service::poll
    );

    verify(processingService, times(1))
            .process(any());

    verify(inventoryClient, never())
            .fetchProducts(1, 2);
}

    @Test
    void shouldEnforceMaximumPageLimit() {

        when(inventoryClient.fetchProducts(
                anyInt(),
                eq(2)
        )).thenReturn(List.of(
                product(1),
                product(2)
        ));

        assertThrows(
                InventoryClientException.class,
                service::poll
        );

        verify(inventoryClient, times(3))
                .fetchProducts(anyInt(), eq(2));

        verify(inventoryClient, never())
                .fetchProducts(3, 2);
    }

    @Test
    void shouldRejectOversizedPage() {

        when(inventoryClient.fetchProducts(0, 2))
                .thenReturn(List.of(
                        product(1),
                        product(2),
                        product(3)
                ));

        assertThrows(
                InventoryClientException.class,
                service::poll
        );

        verifyNoInteractions(processingService);
    }

    private VersionedProductDto product(int id) {

        return new VersionedProductDto(
                1L,
                NOW,
                new ProductDto(
                        id,
                        "PHONE-" + id,
                        "PARTNER-" + id,
                        "iPhone 15",
                        "Single",
                        true,
                        false,
                        "White",
                        null,
                        null,
                        true,
                        List.of("PCS"),
                        List.of()
                )
        );
    }
}