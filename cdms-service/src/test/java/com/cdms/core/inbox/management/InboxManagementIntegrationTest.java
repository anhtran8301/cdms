
package com.cdms.core.inbox.management;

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
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.cdms.contract.product.ProductDto;
import com.cdms.contract.product.VersionedProductDto;
import com.cdms.core.change.application.ProductProcessingService;
import com.cdms.core.change.domain.IngestionSource;
import com.cdms.core.change.domain.ProcessingResult;
import com.cdms.core.change.domain.ProductEvent;
import com.cdms.core.change.persistence.ProductChangeRepository;
import com.cdms.core.change.persistence.ProductSnapshotRepository;
import com.cdms.core.change.query.PageQuery;
import com.cdms.core.inbox.application.InboxProcessingService;
import com.cdms.core.inbox.application.InboxSubmissionService;
import com.cdms.core.inbox.domain.InboxStatus;
import com.cdms.core.inbox.persistence.InboxRepository;
import com.cdms.core.inbox.retry.InboxFailureService;

@SpringBootTest(properties = {
        "cdms.polling.enabled=false",
        "cdms.inbox.worker.enabled=false"
})
@Testcontainers
class InboxManagementIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres =
            new PostgreSQLContainer<>("postgres:17");

    private static final Instant NOW =
            Instant.parse("2026-12-17T04:00:00Z");

    @Autowired
    private InboxManagementService management;

    @Autowired
    private InboxSubmissionService submission;

    @Autowired
    private InboxProcessingService processing;

    @Autowired
    private ProductProcessingService productProcessor;

    @Autowired
    private InboxFailureService failures;

    @Autowired
    private InboxRepository repository;

    @Autowired
    private ProductSnapshotRepository snapshots;

    @Autowired
    private ProductChangeRepository changes;

    @Autowired
    private JdbcClient jdbcClient;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @BeforeEach
    void setUp() throws Exception {

        assertTrue(postgres.isRunning());

        try (var connection = dataSource.getConnection()) {

            assertEquals(
                    postgres.getJdbcUrl(),
                    connection.getMetaData().getURL(),
                    "Refusing to modify a non-test database"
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

    // IT01
    @Test
    void shouldListInboxEvents() {

        long first = submit(1, 1, "White");
        long second = submit(2, 1, "Blue");

        var result = management.getEvents(
                new InboxEventQuery(
                        null,
                        null,
                        new PageQuery(0, 20)
                )
        );

        assertEquals(2, result.items().size());

        assertEquals(
                second,
                result.items().get(0).id()
        );

        assertEquals(
                first,
                result.items().get(1).id()
        );

        assertFalse(result.hasNext());
    }

    // IT02
    @Test
    void shouldFilterByStatusAndProductId() {

        long expected = submit(1, 1, "White");

        markDead(expected);

        markDead(submit(2, 1, "Blue"));

        submit(1, 2, "Green");

        var result = management.getEvents(
                new InboxEventQuery(
                        InboxStatus.DEAD,
                        1,
                        new PageQuery(0, 20)
                )
        );

        assertEquals(1, result.items().size());

        assertEquals(
                expected,
                result.items().getFirst().id()
        );
    }

    // IT03
    @Test
    void shouldPaginateInboxEvents() {

        for (int i = 1; i <= 5; i++) {
            submit(i, 1, "White");
        }

        var firstPage = management.getEvents(
                new InboxEventQuery(
                        null,
                        null,
                        new PageQuery(0, 2)
                )
        );

        assertEquals(2, firstPage.items().size());
        assertTrue(firstPage.hasNext());

        assertEquals(
                5,
                firstPage.items().getFirst().productId()
        );

        var lastPage = management.getEvents(
                new InboxEventQuery(
                        null,
                        null,
                        new PageQuery(2, 2)
                )
        );

        assertEquals(1, lastPage.items().size());
        assertFalse(lastPage.hasNext());

        var emptyPage = management.getEvents(
                new InboxEventQuery(
                        null,
                        null,
                        new PageQuery(3, 2)
                )
        );

        assertTrue(emptyPage.items().isEmpty());
        assertFalse(emptyPage.hasNext());
    }

    // IT04
    @Test
    void shouldReturnEventDetails() {

        long id = submit(1, 13, "Green");

        var event = management.getEvent(id);

        assertEquals(id, event.id());
        assertEquals(1, event.productId());
        assertEquals(13L, event.sourceVersion());
        assertEquals("Green", event.product().color());

        assertEquals(
                InboxStatus.PENDING,
                event.status()
        );
    }

    // IT05
    @Test
    void shouldRejectMissingEvent() {

        assertThrows(
                InboxEventNotFoundException.class,
                () -> management.getEvent(999999)
        );

        assertThrows(
                InboxEventNotFoundException.class,
                () -> management.replay(999999)
        );
    }

    // IT06
    @Test
    void shouldReplayDeadEventWithoutCreatingNewRecord() {

        long id = submit(1, 1, "White");

        markDead(id);

        var before = management.getEvent(id);

        var result = management.replay(id);

        assertEquals(id, result.inboxId());
        assertEquals(InboxStatus.PENDING, result.status());
        assertEquals(0, result.attemptCount());

        var after = management.getEvent(id);

        assertEquals(before.product(), after.product());
        assertEquals(before.contentHash(), after.contentHash());

        assertEquals(
                before.receivedAt(),
                after.receivedAt()
        );

        assertTrue(
                after.nextRetryAt()
                        .isAfter(before.nextRetryAt())
        );

        assertEquals(InboxStatus.PENDING, after.status());
        assertEquals(0, after.attemptCount());

        assertNull(after.lastError());
        assertNull(after.processingResult());
        assertNull(after.processedAt());

        assertEquals(1L, repository.count());
        assertEquals(0L, snapshots.count());
        assertEquals(0L, changes.count());
    }

    // IT07
    @Test
    void shouldRejectPendingEventReplay() {

        long id = submit(1, 1, "White");

        assertThrows(
                InboxReplayConflictException.class,
                () -> management.replay(id)
        );

        assertEquals(
                InboxStatus.PENDING,
                management.getEvent(id).status()
        );
    }

    // IT08
    @Test
    void shouldRejectCompletedEventReplay() {

        long id = submit(1, 1, "White");

        processing.processNext().orElseThrow();

        assertThrows(
                InboxReplayConflictException.class,
                () -> management.replay(id)
        );

        assertEquals(
                InboxStatus.COMPLETED,
                management.getEvent(id).status()
        );

        assertEquals(1L, changes.count());
    }

    // IT09
    @Test
    void shouldAcceptOnlyOneConcurrentReplay()
            throws Exception {

        long id = submit(1, 1, "White");

        markDead(id);

        int requestCount = 20;

        var executor = Executors.newFixedThreadPool(8);
        var start = new CountDownLatch(1);

        var futures =
                new ArrayList<Future<Boolean>>();

        try {

            for (int i = 0; i < requestCount; i++) {

                futures.add(executor.submit(() -> {

                    start.await();

                    try {

                        management.replay(id);

                        return true;

                    } catch (InboxReplayConflictException e) {

                        return false;
                    }
                }));
            }

            start.countDown();

            int accepted = 0;

            for (var future : futures) {

                if (future.get(30, TimeUnit.SECONDS)) {

                    accepted++;
                }
            }

            assertEquals(1, accepted);

            assertEquals(
                    InboxStatus.PENDING,
                    management.getEvent(id).status()
            );

            assertEquals(0, management.getEvent(id).attemptCount());

            assertEquals(1L, repository.count());

        } finally {

            executor.shutdownNow();

            assertTrue(
                    executor.awaitTermination(
                            10, TimeUnit.SECONDS
                    )
            );
        }
    }

    // IT10
    @Test
    void shouldSuccessfullyProcessReplayedEvent() {

        long id = submit(1, 1, "White");

        markDead(id);

        management.replay(id);

        var outcome = processing.processNext()
                .orElseThrow();

        assertEquals(id, outcome.inboxId());

        assertEquals(
                ProcessingResult.NEW,
                outcome.outcome().result()
        );

        assertEquals(
                InboxStatus.COMPLETED,
                management.getEvent(id).status()
        );

        assertEquals(1L, snapshots.count());
        assertEquals(1L, changes.count());
    }

    // IT11
    @Test
    void shouldPreserveBusinessIdempotencyAfterReplay() {

        var event = event(1, 1, "White");

        // Simulate already committed business data.
        productProcessor.process(event);

        long id = submission.submit(event).inboxId();

        markDead(id);

        management.replay(id);

        var result = processing.processNext()
                .orElseThrow();

        assertEquals(
                ProcessingResult.DUPLICATE,
                result.outcome().result()
        );

        assertEquals(1L, snapshots.count());
        assertEquals(1L, changes.count());

        assertEquals(
                InboxStatus.COMPLETED,
                management.getEvent(id).status()
        );
    }

    // IT12
    @Test
    void shouldRejectFailureFromPreviousReplayGeneration() {

        long id = submit(1, 1, "White");

        // Worker A previously observed attempt_count = 0.
        var oldState = management.getEvent(id);

        // Worker B records a permanent failure.
        markDead(id);

        // Operator resets attempt_count to 0.
        management.replay(id);

        assertEquals(
                0,
                management.getEvent(id).attemptCount()
        );

        // Worker A attempts to persist its old failure.
        boolean updated = failures.recordFailure(
                oldState,

                new CannotAcquireLockException(
                        "Outdated worker failure"
                )
        );

        assertFalse(updated);

        var current = management.getEvent(id);

        assertEquals(InboxStatus.PENDING, current.status());
        assertEquals(0, current.attemptCount());
        assertNull(current.lastError());

        assertNotEquals(
                oldState.nextRetryAt(),
                current.nextRetryAt()
        );
    }

    // IT13
    @Test
    void shouldRollbackManualReplay() {

        long id = submit(1, 1, "White");

        markDead(id);

        var before = management.getEvent(id);

        assertThrows(
                IllegalStateException.class,
                () -> transactionTemplate
                        .executeWithoutResult(status -> {

                            management.replay(id);

                            throw new IllegalStateException(
                                    "Simulated rollback"
                            );
                        })
        );

        var after = management.getEvent(id);

        assertEquals(before, after);
        assertEquals(InboxStatus.DEAD, after.status());
    }

    // IT14
    @Test
    void shouldFilterRetryEvents() {

        long retryId = submit(1, 1, "White");

        failures.recordFailure(
                management.getEvent(retryId),

                new CannotAcquireLockException(
                        "Temporary lock timeout"
                )
        );

        markDead(submit(2, 1, "Green"));

        submit(3, 1, "Blue");

        var result = management.getEvents(
                new InboxEventQuery(
                        InboxStatus.RETRY,
                        null,
                        new PageQuery(0, 20)
                )
        );

        assertEquals(1, result.items().size());

        assertEquals(
                retryId,
                result.items().getFirst().id()
        );

        assertEquals(
                InboxStatus.RETRY,
                result.items().getFirst().status()
        );
    }

    private void markDead(long id) {

        assertTrue(
                failures.recordFailure(
                        management.getEvent(id),

                        new IllegalArgumentException(
                                "Simulated permanent failure"
                        )
                )
        );

        assertEquals(
                InboxStatus.DEAD,
                management.getEvent(id).status()
        );
    }

    private long submit(
            int productId,
            long version,
            String color
    ) {

        return submission.submit(
                event(productId, version, color)
        ).inboxId();
    }

    private ProductEvent event(
            int productId,
            long version,
            String color
    ) {

        return new ProductEvent(
                IngestionSource.WEBHOOK,

                new VersionedProductDto(
                        version,
                        NOW.plusSeconds(version),

                        new ProductDto(
                                productId,
                                "SKU-" + productId,
                                "PARTNER-" + productId,
                                "Management Test Product",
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
                ),

                NOW
        );
    }
}
