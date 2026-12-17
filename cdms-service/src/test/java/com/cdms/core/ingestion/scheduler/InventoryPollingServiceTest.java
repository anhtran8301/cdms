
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
import com.cdms.core.change.domain.IngestionSource;
import com.cdms.core.change.domain.ProductEvent;
import com.cdms.core.inbox.application.InboxSubmissionService;
import com.cdms.core.inbox.domain.InboxStatus;
import com.cdms.core.inbox.domain.InboxSubmissionResult;
import com.cdms.core.ingestion.inventory.InventoryClient;
import com.cdms.core.ingestion.inventory.InventoryClientException;
import com.cdms.core.ingestion.inventory.InventoryClientProperties;

class InventoryPollingServiceTest {

    private static final Instant NOW =
            Instant.parse("2026-12-13T10:00:00Z");

    private final InventoryClient inventoryClient =
            mock(InventoryClient.class);

    private final InboxSubmissionService submissionService =
            mock(InboxSubmissionService.class);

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
                submissionService,
                inventoryProperties,
                pollingProperties,
                Clock.fixed(NOW, ZoneOffset.UTC)
        );

        // Default behavior: every submission is newly accepted.
        when(submissionService.submit(any()))
                .thenAnswer(invocation -> {

                    ProductEvent event =
                            invocation.getArgument(0);

                    return new InboxSubmissionResult(
                            event.productId(),
                            true,
                            InboxStatus.PENDING
                    );
                });
    }

    // TC01
    @Test
    void shouldSubmitSingleShortPage() {

        when(inventoryClient.fetchProducts(0, 2))
                .thenReturn(List.of(product(1)));

        var summary = service.poll();

        assertEquals(1, summary.pagesFetched());
        assertEquals(1L, summary.productsFetched());
        assertEquals(1L, summary.newlyAccepted());
        assertEquals(0L, summary.duplicateSubmissions());
        assertEquals(1L, summary.totalSubmitted());

        verify(submissionService, times(1))
                .submit(any());

        verify(inventoryClient, never())
                .fetchProducts(1, 2);
    }

    // TC02
    @Test
    void shouldSubmitMultiplePages() {

        when(inventoryClient.fetchProducts(0, 2))
                .thenReturn(List.of(
                        product(1),
                        product(2)
                ));

        when(inventoryClient.fetchProducts(1, 2))
                .thenReturn(List.of(product(3)));

        var summary = service.poll();

        assertEquals(2, summary.pagesFetched());
        assertEquals(3L, summary.productsFetched());
        assertEquals(3L, summary.newlyAccepted());
        assertEquals(0L, summary.duplicateSubmissions());
        assertEquals(3L, summary.totalSubmitted());

        verify(submissionService, times(3))
                .submit(any());

        verify(inventoryClient, never())
                .fetchProducts(2, 2);
    }

    // TC03
    @Test
    void shouldStopOnEmptyPage() {

        when(inventoryClient.fetchProducts(0, 2))
                .thenReturn(List.of());

        var summary = service.poll();

        assertEquals(1, summary.pagesFetched());
        assertEquals(0L, summary.productsFetched());
        assertEquals(0L, summary.newlyAccepted());
        assertEquals(0L, summary.duplicateSubmissions());
        assertEquals(0L, summary.totalSubmitted());

        verifyNoInteractions(submissionService);

        verify(inventoryClient, never())
                .fetchProducts(1, 2);
    }

    // TC04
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
        assertEquals(2L, summary.productsFetched());
        assertEquals(2L, summary.newlyAccepted());
        assertEquals(0L, summary.duplicateSubmissions());

        verify(submissionService, times(2))
                .submit(any());

        verify(inventoryClient)
                .fetchProducts(1, 2);

        verify(inventoryClient, never())
                .fetchProducts(2, 2);
    }

    // TC05
    @Test
    void shouldCreateSchedulerProductEvents() {

        var product = product(1);

        when(inventoryClient.fetchProducts(0, 2))
                .thenReturn(List.of(product));

        service.poll();

        var captor = ArgumentCaptor.forClass(
                ProductEvent.class
        );

        verify(submissionService)
                .submit(captor.capture());

        var event = captor.getValue();

        assertEquals(
                IngestionSource.SCHEDULER,
                event.source()
        );

        assertEquals(product, event.data());
        assertEquals(NOW, event.receivedAt());
    }

    // TC06
    @Test
    void shouldAggregateSubmissionResults() {

        when(inventoryClient.fetchProducts(0, 2))
                .thenReturn(List.of(
                        product(1),
                        product(2)
                ));

        when(inventoryClient.fetchProducts(1, 2))
                .thenReturn(List.of(product(3)));

        doReturn(
                new InboxSubmissionResult(
                        101L,
                        true,
                        InboxStatus.PENDING
                ),
                new InboxSubmissionResult(
                        102L,
                        true,
                        InboxStatus.PENDING
                ),
                new InboxSubmissionResult(
                        103L,
                        false,
                        InboxStatus.COMPLETED
                )
        ).when(submissionService).submit(any());

        var summary = service.poll();

        assertEquals(2, summary.pagesFetched());
        assertEquals(3L, summary.productsFetched());

        assertEquals(2L, summary.newlyAccepted());
        assertEquals(1L, summary.duplicateSubmissions());
        assertEquals(3L, summary.totalSubmitted());

        verify(submissionService, times(3))
                .submit(any());
    }

    // TC07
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

        verifyNoInteractions(submissionService);

        verify(inventoryClient, never())
                .fetchProducts(1, 2);
    }

    // TC08
    @Test
    void shouldStopWhenInboxSubmissionFails() {

        when(inventoryClient.fetchProducts(0, 2))
                .thenReturn(List.of(
                        product(1),
                        product(2)
                ));

        doThrow(
                new IllegalStateException(
                        "Database unavailable"
                )
        ).when(submissionService).submit(any());

        assertThrows(
                IllegalStateException.class,
                service::poll
        );

        verify(submissionService, times(1))
                .submit(any());

        verify(inventoryClient, never())
                .fetchProducts(1, 2);
    }

    // TC09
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
                IllegalStateException.class,
                service::poll
        );

        verify(inventoryClient, times(3))
                .fetchProducts(anyInt(), eq(2));

        verify(submissionService, times(6))
                .submit(any());

        verify(inventoryClient, never())
                .fetchProducts(3, 2);
    }

    // TC10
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

        verifyNoInteractions(submissionService);

        verify(inventoryClient, never())
                .fetchProducts(1, 2);
    }

    // TC11 - New
    @Test
    void shouldCountAllDuplicateSubmissions() {

        when(inventoryClient.fetchProducts(0, 2))
                .thenReturn(List.of(
                        product(1),
                        product(2)
                ));

        when(inventoryClient.fetchProducts(1, 2))
                .thenReturn(List.of(product(3)));

        doReturn(
                new InboxSubmissionResult(
                        101L,
                        false,
                        InboxStatus.PENDING
                ),
                new InboxSubmissionResult(
                        102L,
                        false,
                        InboxStatus.COMPLETED
                ),
                new InboxSubmissionResult(
                        103L,
                        false,
                        InboxStatus.RETRY
                )
        ).when(submissionService).submit(any());

        var summary = service.poll();

        assertEquals(2, summary.pagesFetched());
        assertEquals(3L, summary.productsFetched());

        assertEquals(0L, summary.newlyAccepted());
        assertEquals(3L, summary.duplicateSubmissions());
        assertEquals(3L, summary.totalSubmitted());

        verify(submissionService, times(3))
                .submit(any());
    }

    // TC12 - New
    @Test
    void shouldStopAfterPartialSubmissionFailure() {

        when(inventoryClient.fetchProducts(0, 2))
                .thenReturn(List.of(
                        product(1),
                        product(2)
                ));

        doReturn(
                new InboxSubmissionResult(
                        101L,
                        true,
                        InboxStatus.PENDING
                )
        ).doThrow(
                new IllegalStateException(
                        "Database unavailable"
                )
        ).when(submissionService).submit(any());

        assertThrows(
                IllegalStateException.class,
                service::poll
        );

        var captor = ArgumentCaptor.forClass(
                ProductEvent.class
        );

        verify(submissionService, times(2))
                .submit(captor.capture());

        var submittedEvents = captor.getAllValues();

        assertEquals(
                1,
                submittedEvents.get(0).productId()
        );

        assertEquals(
                2,
                submittedEvents.get(1).productId()
        );

        verify(inventoryClient, never())
                .fetchProducts(1, 2);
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
