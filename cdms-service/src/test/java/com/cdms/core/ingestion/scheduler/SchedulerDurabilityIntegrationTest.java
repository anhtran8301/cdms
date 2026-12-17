
package com.cdms.core.ingestion.scheduler;

import java.time.Instant;
import java.util.List;

import javax.sql.DataSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.when;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.cdms.contract.product.ProductDto;
import com.cdms.contract.product.VersionedProductDto;
import com.cdms.core.change.domain.IngestionSource;
import com.cdms.core.change.domain.ProcessingResult;
import com.cdms.core.change.persistence.ProductChangeRepository;
import com.cdms.core.change.persistence.ProductSnapshotRepository;
import com.cdms.core.inbox.application.InboxProcessingCoordinator;
import com.cdms.core.inbox.domain.InboxStatus;
import com.cdms.core.inbox.persistence.InboxRepository;
import com.cdms.core.ingestion.inventory.InventoryClient;

@SpringBootTest(properties = {
        "cdms.polling.enabled=false",
        "cdms.inbox.worker.enabled=false",
        "cdms.inventory.page-size=2"
})
@Testcontainers
class SchedulerDurabilityIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres =
            new PostgreSQLContainer<>("postgres:17");

    @MockitoBean
    private InventoryClient inventoryClient;

    @Autowired
    private InventoryPollingService pollingService;

    @Autowired
    private InboxProcessingCoordinator coordinator;

    @Autowired
    private InboxRepository inboxRepository;

    @Autowired
    private ProductSnapshotRepository snapshots;

    @Autowired
    private ProductChangeRepository changes;

    @Autowired
    private JdbcClient jdbcClient;

    @Autowired
    private DataSource dataSource;

    @BeforeEach
    void setUp() throws Exception {

        assertTrue(postgres.isRunning());

        try (var connection = dataSource.getConnection()) {

            assertEquals(
                    postgres.getJdbcUrl(),
                    connection.getMetaData().getURL(),
                    "Refusing to modify non-test database"
            );
        }

        jdbcClient.sql("""
                TRUNCATE TABLE
                    product_event_inbox,
                    product_changes,
                    product_snapshots
                RESTART IDENTITY
                """).update();
    }

    @Test
    void shouldDurablySubmitProductsWithoutProcessing() {

        prepareThreeProducts();

        var summary = pollingService.poll();

        assertEquals(2, summary.pagesFetched());
        assertEquals(3L, summary.productsFetched());
        assertEquals(3L, summary.newlyAccepted());
        assertEquals(0L, summary.duplicateSubmissions());

        assertEquals(3L, inboxRepository.count());
        assertEquals(3L, countByStatus("PENDING"));

        assertEquals(0L, snapshots.count());
        assertEquals(0L, changes.count());

        assertEquals(
                3L,
                jdbcClient.sql("""
                        SELECT COUNT(*)
                        FROM product_event_inbox
                        WHERE ingestion_source = 'SCHEDULER'
                        """)
                        .query(Long.class)
                        .single()
        );
    }

    @Test
    void shouldDeduplicateRepeatedPollingCycles() {

        prepareThreeProducts();

        var first = pollingService.poll();
        var second = pollingService.poll();

        assertEquals(3L, first.newlyAccepted());

        assertEquals(0L, second.newlyAccepted());
        assertEquals(3L, second.duplicateSubmissions());

        assertEquals(3L, inboxRepository.count());
        assertEquals(0L, changes.count());
    }

    @Test
    void shouldProcessSubmittedProductsAsynchronously() {

        prepareThreeProducts();

        pollingService.poll();

        for (int i = 0; i < 3; i++) {

            var result = coordinator.processNext()
                    .orElseThrow();

            assertEquals(
                    ProcessingResult.NEW,
                    result.outcome().result()
            );

            var event = inboxRepository
                    .findById(result.inboxId())
                    .orElseThrow();

            assertEquals(
                    IngestionSource.SCHEDULER,
                    event.ingestionSource()
            );

            assertEquals(
                    InboxStatus.COMPLETED,
                    event.status()
            );
        }

        assertTrue(coordinator.processNext().isEmpty());

        assertEquals(3L, snapshots.count());
        assertEquals(3L, changes.count());
        assertEquals(3L, countByStatus("COMPLETED"));
    }

    @Test
    void shouldSubmitNewVersionWithoutDuplicatingOldVersion() {

        when(inventoryClient.fetchProducts(0, 2))
                .thenReturn(List.of(
                        product(1, 1, "White")
                ));

        pollingService.poll();

        coordinator.processNext().orElseThrow();

        when(inventoryClient.fetchProducts(0, 2))
                .thenReturn(List.of(
                        product(1, 2, "Green")
                ));

        var summary = pollingService.poll();

        assertEquals(1L, summary.newlyAccepted());

        var before = snapshots.findById(1)
                .orElseThrow();

        assertEquals(1L, before.sourceVersion());

        var processed = coordinator.processNext()
                .orElseThrow();

        assertEquals(
                ProcessingResult.UPDATED,
                processed.outcome().result()
        );

        var after = snapshots.findById(1)
                .orElseThrow();

        assertEquals(2L, after.sourceVersion());
        assertEquals("Green", after.product().color());

        assertEquals(2L, inboxRepository.count());
        assertEquals(1L, snapshots.count());
        assertEquals(2L, changes.count());

        var repeated = pollingService.poll();

        assertEquals(0L, repeated.newlyAccepted());
        assertEquals(1L, repeated.duplicateSubmissions());
    }

    @Test
    void shouldPreserveAcceptedEventsWhenLaterPageFails() {

        when(inventoryClient.fetchProducts(0, 2))
                .thenReturn(List.of(
                        product(1, 1, "White"),
                        product(2, 1, "Blue")
                ));

        when(inventoryClient.fetchProducts(1, 2))
                .thenThrow(
                        new IllegalStateException(
                                "Simulated inventory failure"
                        )
                );

        assertThrows(
                IllegalStateException.class,
                pollingService::poll
        );

        // Previously accepted submissions must remain.
        assertEquals(2L, inboxRepository.count());
        assertEquals(2L, countByStatus("PENDING"));

        assertEquals(0L, snapshots.count());
        assertEquals(0L, changes.count());

        // Inventory recovers. Polling restarts from page 0.
        doReturn(List.of(product(3, 1, "Green")))
                .when(inventoryClient)
                .fetchProducts(1, 2);

        var recovered = pollingService.poll();

        assertEquals(3L, recovered.productsFetched());
        assertEquals(1L, recovered.newlyAccepted());
        assertEquals(2L, recovered.duplicateSubmissions());

        assertEquals(3L, inboxRepository.count());
    }

    private void prepareThreeProducts() {

        when(inventoryClient.fetchProducts(0, 2))
                .thenReturn(List.of(
                        product(1, 1, "White"),
                        product(2, 1, "Blue")
                ));

        when(inventoryClient.fetchProducts(1, 2))
                .thenReturn(List.of(
                        product(3, 1, "Green")
                ));
    }

    private VersionedProductDto product(
            int productId,
            long version,
            String color
    ) {

        return new VersionedProductDto(
                version,
                Instant.parse("2026-12-17T05:00:00Z")
                        .plusSeconds(version),

                new ProductDto(
                        productId,
                        "SKU-" + productId,
                        "PARTNER-" + productId,
                        "Scheduler Test Product",
                        "Single",
                        true,
                        false,
                        color,
                        null,
                        null,
                        true,
                        List.of("PCS"),
                        List.of()
                )
        );
    }

    private long countByStatus(String status) {

        return jdbcClient.sql("""
                SELECT COUNT(*)
                FROM product_event_inbox
                WHERE status = :status
                """)
                .param("status", status)
                .query(Long.class)
                .single();
    }
}
