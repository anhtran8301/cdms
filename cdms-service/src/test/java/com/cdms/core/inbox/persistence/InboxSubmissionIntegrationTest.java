
package com.cdms.core.inbox.persistence;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import javax.sql.DataSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.cdms.contract.product.ProductDto;
import com.cdms.contract.product.VersionedProductDto;
import com.cdms.core.change.domain.IngestionSource;
import com.cdms.core.change.domain.ProductEvent;
import com.cdms.core.change.hashing.ProductContentHasher;
import com.cdms.core.inbox.application.InboxSubmissionService;
import com.cdms.core.inbox.domain.InboxStatus;
import com.cdms.core.inbox.domain.InboxSubmissionResult;

import jakarta.validation.ConstraintViolationException;

@SpringBootTest(properties = {
        "cdms.polling.enabled=false",
        "cdms.inbox.worker.enabled=false"
})
@Testcontainers
class InboxSubmissionIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres =
            new PostgreSQLContainer<>("postgres:17");

    private static final Instant NOW =
            Instant.parse("2026-12-15T07:00:00Z");

    @Autowired
    private InboxSubmissionService submissionService;

    @Autowired
    private InboxRepository repository;

    @Autowired
    private ProductContentHasher hasher;

    @Autowired
    private JdbcClient jdbcClient;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @BeforeEach
    void setUp() throws Exception {

        assertTrue(postgres.isRunning());

        // Verify the actual JDBC connection before TRUNCATE.
        try (var connection = dataSource.getConnection()) {

            assertEquals(
                    postgres.getJdbcUrl(),
                    connection.getMetaData().getURL(),
                    "Refusing to truncate a non-test database"
            );
        }

        jdbcClient.sql("""
                TRUNCATE TABLE product_event_inbox
                RESTART IDENTITY
                """).update();
    }

    // IT01
    @Test
    void shouldPersistNewPendingEvent() {

        var result = submissionService.submit(
                event(1, 13, "Green",
                        IngestionSource.WEBHOOK)
        );

        assertTrue(result.newlyAccepted());

        assertEquals(
                InboxStatus.PENDING,
                result.status()
        );

        assertTrue(result.inboxId() > 0);

        assertEquals(1L, repository.count());

        var stored = repository
                .findById(result.inboxId())
                .orElseThrow();

        assertEquals(0, stored.attemptCount());
        assertNull(stored.processingResult());
        assertNull(stored.processedAt());

        assertNoBusinessWrites();
    }

    // IT02
    @Test
    void shouldPreserveCompleteEventPayload() {

        var event = event(
                1, 13, "Green",
                IngestionSource.EXCEL
        );

        var result =
                submissionService.submit(event);

        var stored = repository
                .findById(result.inboxId())
                .orElseThrow();

        assertEquals(1, stored.productId());
        assertEquals(13L, stored.sourceVersion());

        assertEquals(
                IngestionSource.EXCEL,
                stored.ingestionSource()
        );

        assertEquals(
                event.data().product(),
                stored.product()
        );

        assertEquals(
                event.data().sourceUpdatedAt(),
                stored.sourceUpdatedAt()
        );

        assertEquals(
                event.receivedAt(),
                stored.receivedAt()
        );

        assertEquals(
                hasher.hash(event.data().product()),
                stored.contentHash()
        );

        assertEquals(
                event,
                stored.toProductEvent()
        );
    }

    // IT03
    @Test
    void shouldDeduplicateAcrossThreeSources() {

        var webhook = submissionService.submit(
                event(1, 13, "Green",
                        IngestionSource.WEBHOOK)
        );

        var scheduler = submissionService.submit(
                event(1, 13, "Green",
                        IngestionSource.SCHEDULER)
        );

        var excel = submissionService.submit(
                event(1, 13, "Green",
                        IngestionSource.EXCEL)
        );

        assertTrue(webhook.newlyAccepted());

        assertFalse(scheduler.newlyAccepted());
        assertFalse(excel.newlyAccepted());

        assertEquals(
                webhook.inboxId(),
                scheduler.inboxId()
        );

        assertEquals(
                webhook.inboxId(),
                excel.inboxId()
        );

        assertEquals(1L, repository.count());

        var stored = repository
                .findById(webhook.inboxId())
                .orElseThrow();

        assertEquals(
                IngestionSource.WEBHOOK,
                stored.ingestionSource()
        );

        assertNoBusinessWrites();
    }

    // IT04
    @Test
    void shouldAcceptSameVersionWithDifferentHash() {

        var first = submissionService.submit(
                event(1, 13, "Green",
                        IngestionSource.WEBHOOK)
        );

        var second = submissionService.submit(
                event(1, 13, "Red",
                        IngestionSource.EXCEL)
        );

        assertTrue(first.newlyAccepted());
        assertTrue(second.newlyAccepted());

        assertNotEquals(
                first.inboxId(),
                second.inboxId()
        );

        assertEquals(2L, repository.count());

        assertNoBusinessWrites();
    }

    // IT05
    @Test
    void shouldAcceptSameContentWithNewerVersion() {

        var first = submissionService.submit(
                event(1, 13, "Green",
                        IngestionSource.WEBHOOK)
        );

        var second = submissionService.submit(
                event(1, 14, "Green",
                        IngestionSource.WEBHOOK)
        );

        assertTrue(first.newlyAccepted());
        assertTrue(second.newlyAccepted());

        var storedFirst = repository
                .findById(first.inboxId())
                .orElseThrow();

        var storedSecond = repository
                .findById(second.inboxId())
                .orElseThrow();

        assertEquals(
                storedFirst.contentHash(),
                storedSecond.contentHash()
        );

        assertNotEquals(
                first.inboxId(),
                second.inboxId()
        );

        assertEquals(2L, repository.count());
    }

    // IT06
    @Test
    void shouldAcceptDifferentProducts() {

        var first = submissionService.submit(
                event(1, 13, "Green",
                        IngestionSource.WEBHOOK)
        );

        var second = submissionService.submit(
                event(2, 13, "Green",
                        IngestionSource.WEBHOOK)
        );

        assertTrue(first.newlyAccepted());
        assertTrue(second.newlyAccepted());

        assertEquals(2L, repository.count());
    }

    // IT07
    @Test
    void shouldDeduplicate100ConcurrentSubmissions()
            throws Exception {

        int requestCount = 100;

        var executor =
                Executors.newFixedThreadPool(8);

        var start = new CountDownLatch(1);

        var futures =
                new ArrayList<
                        Future<InboxSubmissionResult>
                >();

        try {

            var sources = IngestionSource.values();

            for (int i = 0; i < requestCount; i++) {

                var source =
                        sources[i % sources.length];

                var event = event(
                        1, 13, "Green", source
                );

                futures.add(
                        executor.submit(() -> {

                            start.await();

                            return submissionService
                                    .submit(event);
                        })
                );
            }

            start.countDown();

            var results =
                    new ArrayList<InboxSubmissionResult>();

            for (var future : futures) {

                results.add(
                        future.get(
                                30,
                                TimeUnit.SECONDS
                        )
                );
            }

            assertEquals(
                    100,
                    results.size()
            );

            assertEquals(
                    1L,
                    results.stream()
                            .filter(InboxSubmissionResult
                                    ::newlyAccepted)
                            .count()
            );

            assertEquals(
                    99L,
                    results.stream()
                            .filter(result ->
                                    !result.newlyAccepted())
                            .count()
            );

            assertEquals(
                    1L,
                    results.stream()
                            .map(InboxSubmissionResult::inboxId)
                            .distinct()
                            .count()
            );

            assertTrue(
                    results.stream().allMatch(result ->
                            result.status()
                                    == InboxStatus.PENDING)
            );

            assertEquals(1L, repository.count());

            assertNoBusinessWrites();

        } finally {

            executor.shutdownNow();

            assertTrue(
                    executor.awaitTermination(
                            10,
                            TimeUnit.SECONDS
                    )
            );
        }
    }

    // IT08
    @Test
    void shouldReturnExistingCompletedStatus() {

        var event = event(
                1, 13, "Green",
                IngestionSource.WEBHOOK
        );

        var first =
                submissionService.submit(event);

        jdbcClient.sql("""
                UPDATE product_event_inbox
                SET status = 'COMPLETED',
                    processing_result = 'NEW',
                    processed_at = NOW()
                WHERE id = :id
                """)
                .param("id", first.inboxId())
                .update();

        var duplicate =
                submissionService.submit(event);

        assertFalse(duplicate.newlyAccepted());

        assertEquals(
                first.inboxId(),
                duplicate.inboxId()
        );

        assertEquals(
                InboxStatus.COMPLETED,
                duplicate.status()
        );

        assertEquals(1L, repository.count());
    }

    // IT09
    @Test
    void shouldRejectInvalidEventBeforePersistence() {

        var invalidProduct = new ProductDto(
                1,
                "PHONE001",
                "PARTNER001",
                "Test Product",
                "Single",
                null, // hasSerial is required
                false,
                "Green",
                null,
                null,
                true,
                List.of("PCS"),
                List.of()
        );

        var invalidEvent = new ProductEvent(
                IngestionSource.WEBHOOK,
                new VersionedProductDto(
                        13L,
                        NOW,
                        invalidProduct
                ),
                NOW
        );

        assertThrows(
                ConstraintViolationException.class,
                () -> submissionService.submit(
                        invalidEvent
                )
        );

        assertEquals(0L, repository.count());
    }

    // IT10
    @Test
    void shouldRollbackSubmissionWithOuterTransaction() {

        var event = event(
                1, 13, "Green",
                IngestionSource.WEBHOOK
        );

        assertThrows(
                IllegalStateException.class,
                () -> transactionTemplate
                        .executeWithoutResult(status -> {

                            var result =
                                    submissionService.submit(
                                            event
                                    );

                            assertTrue(
                                    result.newlyAccepted()
                            );

                            assertEquals(
                                    1L,
                                    repository.count()
                            );

                            throw new IllegalStateException(
                                    "Simulated rollback"
                            );
                        })
        );

        assertEquals(0L, repository.count());

        // Retrying the rolled-back submission is safe.
        var retry = submissionService.submit(event);

        assertTrue(retry.newlyAccepted());

        assertEquals(1L, repository.count());
    }

    // IT11
    @Test
    void shouldFindEventByIdentity() {

        var event = event(
                1, 13, "Green",
                IngestionSource.WEBHOOK
        );

        var result =
                submissionService.submit(event);

        String hash = hasher.hash(
                event.data().product()
        );

        var stored = repository.findByIdentity(
                1,
                13L,
                hash
        ).orElseThrow();

        assertEquals(
                result.inboxId(),
                stored.id()
        );
    }

    // IT12
    @Test
    void shouldReturnEmptyForMissingInboxRecord() {

        assertTrue(
                repository.findById(999999L)
                        .isEmpty()
        );

        assertTrue(
                repository.findByIdentity(
                        1,
                        13L,
                        "a".repeat(64)
                ).isEmpty()
        );
    }

    // =============================================
    // Helpers
    // =============================================

    private ProductEvent event(
            int productId,
            long version,
            String color,
            IngestionSource source
    ) {

        var product = new ProductDto(
                productId,
                "SKU-" + productId,
                "PARTNER-" + productId,
                "Inbox Test Product",
                "Single",
                true,
                false,
                color,
                null,
                null,
                true,
                List.of("PCS"),
                List.of()
        );

        return new ProductEvent(
                source,
                new VersionedProductDto(
                        version,
                        NOW.plusSeconds(version),
                        product
                ),
                NOW
        );
    }

    private void assertNoBusinessWrites() {

        Long snapshots = jdbcClient.sql("""
                SELECT COUNT(*)
                FROM product_snapshots
                """)
                .query(Long.class)
                .single();

        Long changes = jdbcClient.sql("""
                SELECT COUNT(*)
                FROM product_changes
                """)
                .query(Long.class)
                .single();

        assertEquals(0L, snapshots);
        assertEquals(0L, changes);
    }
}
