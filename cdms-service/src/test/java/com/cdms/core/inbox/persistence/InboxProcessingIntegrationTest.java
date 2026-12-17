
package com.cdms.core.inbox.persistence;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DataIntegrityViolationException;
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
import com.cdms.core.inbox.application.InboxProcessingCoordinator;
import com.cdms.core.inbox.application.InboxProcessingService;
import com.cdms.core.inbox.application.InboxSubmissionService;
import com.cdms.core.inbox.domain.InboxProcessingResult;
import com.cdms.core.inbox.domain.InboxStatus;
import com.cdms.core.inbox.retry.InboxFailureService;

@SpringBootTest(properties = {
        "cdms.polling.enabled=false",
        "cdms.inbox.worker.enabled=false"
})
@Testcontainers
class InboxProcessingIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres =
            new PostgreSQLContainer<>("postgres:17");

    private static final Instant NOW =
            Instant.parse("2026-12-15T08:00:00Z");

    @Autowired
    private InboxSubmissionService submissionService;

    @Autowired
    private InboxProcessingService processingService;

    @Autowired
    private ProductProcessingService productProcessor;

    @Autowired
    private InboxRepository inboxRepository;

    @Autowired
    private ProductSnapshotRepository snapshotRepository;

    @Autowired
    private ProductChangeRepository changeRepository;

    @Autowired
    private JdbcClient jdbcClient;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Autowired
        private InboxProcessingCoordinator coordinator;

        @Autowired
        private InboxFailureService failureService;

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

        removeFailureConstraints();

        jdbcClient.sql("""
                TRUNCATE TABLE
                    product_event_inbox,
                    product_changes,
                    product_snapshots
                RESTART IDENTITY
                """).update();
    }

    @AfterEach
    void cleanUp() throws Exception {

        if (!postgres.isRunning()) {
            return;
        }

        try (var connection = dataSource.getConnection()) {

            assertEquals(
                    postgres.getJdbcUrl(),
                    connection.getMetaData().getURL()
            );
        }

        removeFailureConstraints();
    }

    // IT01
    @Test
    void shouldReturnEmptyWhenInboxIsEmpty() {

        assertTrue(
                processingService.processNext().isEmpty()
        );

        assertCounts(0, 0, 0);
    }

    // IT02
    @Test
    void shouldProcessNewEventAtomically() {

        long id = submit(1, 1, "White");

        assertCounts(1, 0, 0);

        process(id, ProcessingResult.NEW);

        assertCompleted(id, ProcessingResult.NEW);

        assertSnapshot(1, 1, "White");

        assertCounts(1, 1, 1);
    }

    // IT03
    @Test
    void shouldProcessNewerVersion() {

        long first = submit(1, 1, "White");

        process(first, ProcessingResult.NEW);

        long second = submit(1, 2, "Green");

        process(second, ProcessingResult.UPDATED);

        assertCompleted(
                second,
                ProcessingResult.UPDATED
        );

        assertSnapshot(1, 2, "Green");

        assertCounts(2, 1, 2);
    }

    // IT04
    @Test
    void shouldCompleteDuplicateBusinessEvent() {

        // Simulate a snapshot created by the previous
        // synchronous ingestion path.
        productProcessor.process(
                event(1, 1, "White")
        );

        long id = submit(1, 1, "White");

        process(id, ProcessingResult.DUPLICATE);

        assertCompleted(
                id,
                ProcessingResult.DUPLICATE
        );

        assertSnapshot(1, 1, "White");

        assertCounts(1, 1, 1);
    }

    // IT05
    @Test
    void shouldCompleteStaleEvent() {

        productProcessor.process(
                event(1, 3, "Blue")
        );

        long id = submit(1, 2, "Red");

        process(id, ProcessingResult.STALE);

        assertCompleted(id, ProcessingResult.STALE);

        assertSnapshot(1, 3, "Blue");

        assertCounts(1, 1, 1);
    }

    // IT06
    @Test
    void shouldCompleteConflictEvent() {

        productProcessor.process(
                event(1, 1, "White")
        );

        long id = submit(1, 1, "Red");

        process(id, ProcessingResult.CONFLICT);

        assertCompleted(id, ProcessingResult.CONFLICT);

        assertSnapshot(1, 1, "White");

        assertCounts(1, 1, 1);
    }

    // IT07
    @Test
    void shouldAdvanceVersionWithoutNewHistory() {

        productProcessor.process(
                event(1, 1, "White")
        );

        long id = submit(1, 2, "White");

        process(id, ProcessingResult.NO_CHANGE);

        assertCompleted(id, ProcessingResult.NO_CHANGE);

        assertSnapshot(1, 2, "White");

        assertCounts(1, 1, 1);
    }

    // IT08
    @Test
    void shouldSkipRetryEventBeforeScheduledTime() {

        long id = submit(1, 1, "White");

        jdbcClient.sql("""
                UPDATE product_event_inbox
                SET status = 'RETRY',
                    attempt_count = 1,
                    next_retry_at = NOW() + INTERVAL '1 hour',
                    last_error = 'Simulated failure'
                WHERE id = :id
                """)
                .param("id", id)
                .update();

        assertTrue(
                processingService.processNext().isEmpty()
        );

        assertEquals(
                InboxStatus.RETRY,
                inboxRepository.findById(id)
                        .orElseThrow()
                        .status()
        );

        assertCounts(1, 0, 0);
    }

    // IT09
    @Test
    void shouldProcessDueRetryEvent() {

        long id = submit(1, 1, "White");

        jdbcClient.sql("""
                UPDATE product_event_inbox
                SET status = 'RETRY',
                    attempt_count = 1,
                    next_retry_at = NOW() - INTERVAL '1 second',
                    last_error = 'Simulated failure'
                WHERE id = :id
                """)
                .param("id", id)
                .update();

        process(id, ProcessingResult.NEW);

        assertCompleted(id, ProcessingResult.NEW);

        var stored = inboxRepository
                .findById(id)
                .orElseThrow();

        assertEquals(1, stored.attemptCount());
        assertNull(stored.lastError());

        assertCounts(1, 1, 1);
    }

    // IT10
    @Test
    void shouldRejectClaimOutsideTransaction() {

        assertThrows(
                IllegalStateException.class,
                inboxRepository::claimNext
        );
    }

    // IT11
    @Test
    void shouldSkipLockedInboxRow()
            throws Exception {

        long first = submit(1, 1, "White");
        long second = submit(2, 1, "Green");

        var locked = new CountDownLatch(1);

        var release = new CountDownLatch(1);

        var executor =
                Executors.newFixedThreadPool(2);

        try {

            var lockHolder = executor.submit(() -> {

                transactionTemplate.executeWithoutResult(
                        status -> {

                            var claimed = inboxRepository
                                    .claimNext()
                                    .orElseThrow();

                            assertEquals(
                                    first,
                                    claimed.id()
                            );

                            locked.countDown();

                            await(release);
                        }
                );
            });

            assertTrue(
                    locked.await(
                            10, TimeUnit.SECONDS
                    )
            );

            var processingFuture = executor.submit(
                    () -> processingService.processNext()
            );

            var result = processingFuture
                    .get(10, TimeUnit.SECONDS)
                    .orElseThrow();

            // First row remains locked by another transaction.
            // Processing must skip it and claim the second row.
            assertEquals(second, result.inboxId());

            assertCompleted(
                    second,
                    ProcessingResult.NEW
            );

            assertEquals(
                    InboxStatus.PENDING,
                    inboxRepository.findById(first)
                            .orElseThrow()
                            .status()
            );

            release.countDown();

            lockHolder.get(
                    10, TimeUnit.SECONDS
            );

            // After releasing the first lock, it is claimable.
            process(first, ProcessingResult.NEW);

            assertCounts(2, 2, 2);

        } finally {

            release.countDown();

            executor.shutdownNow();

            assertTrue(
                    executor.awaitTermination(
                            15, TimeUnit.SECONDS
                    )
            );
        }
    }

    // IT12
    @Test
    void shouldProcessEventsConcurrentlyWithoutDuplicates()
            throws Exception {

        int eventCount = 20;

        for (int i = 1; i <= eventCount; i++) {

            submit(i, 1, "White");
        }

        var start = new CountDownLatch(1);

        var executor =
                Executors.newFixedThreadPool(8);

        var futures = new ArrayList<
                Future<Optional<InboxProcessingResult>>
        >();

        try {

            for (int i = 0; i < 40; i++) {

                futures.add(executor.submit(() -> {

                    start.await();

                    return processingService.processNext();
                }));
            }

            start.countDown();

            var processed =
                    new ArrayList<InboxProcessingResult>();

            for (var future : futures) {

                future.get(30, TimeUnit.SECONDS)
                        .ifPresent(processed::add);
            }

            assertEquals(
                    eventCount,
                    processed.size()
            );

            assertEquals(
                    (long) eventCount,
                    processed.stream()
                            .map(InboxProcessingResult::inboxId)
                            .distinct()
                            .count()
            );

            assertTrue(
                    processed.stream().allMatch(
                            result -> result.outcome().result()
                                    == ProcessingResult.NEW
                    )
            );

            assertEquals(
                    (long) eventCount,
                    countByStatus("COMPLETED")
            );

            assertEquals(
                    0L,
                    countByStatus("PROCESSING")
            );

            assertEquals(
                    0L,
                    countByStatus("PENDING")
            );

            assertCounts(
                    eventCount,
                    eventCount,
                    eventCount
            );

        } finally {

            executor.shutdownNow();

            assertTrue(
                    executor.awaitTermination(
                            10, TimeUnit.SECONDS
                    )
            );
        }
    }

    // IT13
    @Test
    void shouldRollbackEverythingWhenHistoryInsertFails() {

        long id = submit(1, 1, "White");

        jdbcClient.sql("""
                ALTER TABLE product_changes
                ADD CONSTRAINT test_reject_inbox_history
                CHECK (FALSE) NOT VALID
                """).update();

        assertThrows(
                DataIntegrityViolationException.class,
                processingService::processNext
        );

        assertPending(id);

        // Snapshot INSERT happened before history INSERT,
        // but both must be rolled back.
        assertCounts(1, 0, 0);

        removeFailureConstraints();

        process(id, ProcessingResult.NEW);

        assertCompleted(id, ProcessingResult.NEW);

        assertCounts(1, 1, 1);
    }

    // IT14
    @Test
    void shouldRollbackBusinessWritesWhenCompletionFails() {

        // Establish an existing business state.
        productProcessor.process(
                event(1, 1, "White")
        );

        long id = submit(1, 2, "Green");

        // Allow PROCESSING but reject COMPLETED.
        jdbcClient.sql("""
                ALTER TABLE product_event_inbox
                ADD CONSTRAINT test_reject_inbox_completion
                CHECK (status <> 'COMPLETED') NOT VALID
                """).update();

        assertThrows(
                DataIntegrityViolationException.class,
                processingService::processNext
        );

        // Inbox status must return to PENDING.
        assertPending(id);

        // Product update and new history must both roll back.
        assertSnapshot(1, 1, "White");

        assertCounts(1, 1, 1);

        removeFailureConstraints();

        // The same event can now be processed safely.
        process(id, ProcessingResult.UPDATED);

        assertCompleted(id, ProcessingResult.UPDATED);

        assertSnapshot(1, 2, "Green");

        assertCounts(1, 1, 2);

        // Completed events must not be claimed again.
        assertTrue(
                processingService.processNext().isEmpty()
        );
    }

    // =============================================
    // Helper methods
    // =============================================

    private long submit(
            int productId,
            long version,
            String color
    ) {

        return submissionService.submit(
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
                                "Inbox Processing Test",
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

    private void process(
            long expectedInboxId,
            ProcessingResult expectedResult
    ) {

        var result = processingService
                .processNext()
                .orElseThrow();

        assertEquals(
                expectedInboxId,
                result.inboxId()
        );

        assertEquals(
                expectedResult,
                result.outcome().result()
        );
    }

    private void assertCompleted(
            long inboxId,
            ProcessingResult expectedResult
    ) {

        var stored = inboxRepository
                .findById(inboxId)
                .orElseThrow();

        assertEquals(
                InboxStatus.COMPLETED,
                stored.status()
        );

        assertEquals(
                expectedResult,
                stored.processingResult()
        );

        assertNotNull(stored.processedAt());

        assertFalse(stored.isClaimableAt(
                Instant.now()
        ));
    }

    private void assertPending(long inboxId) {

        var stored = inboxRepository
                .findById(inboxId)
                .orElseThrow();

        assertEquals(
                InboxStatus.PENDING,
                stored.status()
        );

        assertNull(stored.processingResult());
        assertNull(stored.processedAt());

        assertEquals(0, stored.attemptCount());
    }

    private void assertSnapshot(
            int productId,
            long version,
            String color
    ) {

        var stored = snapshotRepository
                .findById(productId)
                .orElseThrow();

        assertEquals(
                version,
                stored.sourceVersion()
        );

        assertEquals(
                color,
                stored.product().color()
        );
    }

    private void assertCounts(
            long inboxEvents,
            long snapshots,
            long changes
    ) {

        assertEquals(
                inboxEvents,
                inboxRepository.count()
        );

        assertEquals(
                snapshots,
                snapshotRepository.count()
        );

        assertEquals(
                changes,
                changeRepository.count()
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

    private void removeFailureConstraints() {

        jdbcClient.sql("""
                ALTER TABLE product_changes
                DROP CONSTRAINT IF EXISTS
                    test_reject_inbox_history
                """).update();

        jdbcClient.sql("""
                ALTER TABLE product_event_inbox
                DROP CONSTRAINT IF EXISTS
                    test_reject_inbox_completion
                """).update();
    }

    private void await(CountDownLatch latch) {

        try {

            if (!latch.await(
                    20, TimeUnit.SECONDS
            )) {

                throw new IllegalStateException(
                        "Latch timeout"
                );
            }

        } catch (InterruptedException exception) {

            Thread.currentThread().interrupt();

            throw new IllegalStateException(
                    "Interrupted while waiting",
                    exception
            );
        }
    }

    @Test
void shouldScheduleRetryForTransientFailure() {

    long id = submit(1, 1, "White");

    var event = inboxRepository
            .findById(id)
            .orElseThrow();

    Instant before = Instant.now();

    assertTrue(
            failureService.recordFailure(
                    event,
                    new CannotAcquireLockException("Lock timeout")
            )
    );

    var stored = inboxRepository
            .findById(id)
            .orElseThrow();

    assertEquals(InboxStatus.RETRY, stored.status());
    assertEquals(1, stored.attemptCount());

    assertNotNull(stored.lastError());
    assertNull(stored.processedAt());
    assertNull(stored.processingResult());

    assertFalse(stored.nextRetryAt().isBefore(before));

    assertCounts(1, 0, 0);
}

@Test
void shouldBecomeDeadWhenRetryBudgetIsExhausted() {

    long id = submit(1, 1, "White");

    jdbcClient.sql("""
            UPDATE product_event_inbox
            SET status = 'RETRY',
                attempt_count = 5
            WHERE id = :id
            """)
            .param("id", id)
            .update();

    var event = inboxRepository
            .findById(id)
            .orElseThrow();

    assertTrue(
            failureService.recordFailure(
                    event,
                    new CannotAcquireLockException("Lock timeout")
            )
    );

    var stored = inboxRepository
            .findById(id)
            .orElseThrow();

    assertEquals(InboxStatus.DEAD, stored.status());
    assertEquals(6, stored.attemptCount());
    assertNotNull(stored.processedAt());

    assertTrue(processingService.processNext().isEmpty());

    assertCounts(1, 0, 0);
}

@Test
void shouldMoveNonRetryableFailureDirectlyToDead() {

    long id = submit(1, 1, "White");

    var event = inboxRepository
            .findById(id)
            .orElseThrow();

    assertTrue(
            failureService.recordFailure(
                    event,
                    new IllegalArgumentException("Invalid payload")
            )
    );

    var stored = inboxRepository
            .findById(id)
            .orElseThrow();

    assertEquals(InboxStatus.DEAD, stored.status());
    assertEquals(1, stored.attemptCount());

    assertCounts(1, 0, 0);
}

@Test
void shouldNotOverwriteCompletedEventWithRetry() {

    long id = submit(1, 1, "White");

    var previousState = inboxRepository
            .findById(id)
            .orElseThrow();

    process(id, ProcessingResult.NEW);

    boolean updated = failureService.recordFailure(
            previousState,
            new CannotAcquireLockException("Old failure")
    );

    assertFalse(updated);

    assertCompleted(id, ProcessingResult.NEW);

    assertCounts(1, 1, 1);
}

@Test
void shouldRejectDuplicateFailureForSameRetryGeneration() {

    long id = submit(1, 1, "White");

    var previousState = inboxRepository
            .findById(id)
            .orElseThrow();

    var exception =
            new CannotAcquireLockException("Lock timeout");

    assertTrue(
            failureService.recordFailure(
                    previousState,
                    exception
            )
    );

    assertFalse(
            failureService.recordFailure(
                    previousState,
                    exception
            )
    );

    var stored = inboxRepository
            .findById(id)
            .orElseThrow();

    assertEquals(InboxStatus.RETRY, stored.status());
    assertEquals(1, stored.attemptCount());
}

@Test
void shouldCompleteEventAfterRetryBecomesDue() {

    long id = submit(1, 1, "White");

    var event = inboxRepository
            .findById(id)
            .orElseThrow();

    assertTrue(
            failureService.recordFailure(
                    event,
                    new CannotAcquireLockException("Lock timeout")
            )
    );

    jdbcClient.sql("""
            UPDATE product_event_inbox
            SET next_retry_at = NOW() - INTERVAL '1 second'
            WHERE id = :id
            """)
            .param("id", id)
            .update();

    process(id, ProcessingResult.NEW);

    var stored = inboxRepository
            .findById(id)
            .orElseThrow();

    assertEquals(InboxStatus.COMPLETED, stored.status());
    assertEquals(1, stored.attemptCount());
    assertNull(stored.lastError());

    assertCounts(1, 1, 1);
}

@Test
void shouldPersistRetryAfterRealProcessingRollback()
        throws Exception {

    long id = submit(1, 1, "White");

    var locked = new CountDownLatch(1);
    var release = new CountDownLatch(1);

    var executor = Executors.newSingleThreadExecutor();

    try {

        var lockHolder = executor.submit(() -> {

            transactionTemplate.executeWithoutResult(status -> {

                jdbcClient.sql("""
                        SELECT pg_advisory_xact_lock(1001, 1)
                        """)
                        .query((rs, rowNum) -> Boolean.TRUE)
                        .single();

                locked.countDown();

                await(release);
            });
        });

        assertTrue(
                locked.await(10, TimeUnit.SECONDS)
        );

        assertThrows(
                RuntimeException.class,
                coordinator::processNext
        );

        var stored = inboxRepository
                .findById(id)
                .orElseThrow();

        assertEquals(InboxStatus.RETRY, stored.status());
        assertEquals(1, stored.attemptCount());

        assertCounts(1, 0, 0);

        release.countDown();

        lockHolder.get(10, TimeUnit.SECONDS);

        jdbcClient.sql("""
                UPDATE product_event_inbox
                SET next_retry_at = NOW() - INTERVAL '1 second'
                WHERE id = :id
                """)
                .param("id", id)
                .update();

        var recovered = coordinator.processNext()
                .orElseThrow();

        assertEquals(id, recovered.inboxId());

        assertEquals(
                ProcessingResult.NEW,
                recovered.outcome().result()
        );

        assertCompleted(id, ProcessingResult.NEW);

        assertCounts(1, 1, 1);

    } finally {

        release.countDown();

        executor.shutdownNow();

        assertTrue(
                executor.awaitTermination(
                        15, TimeUnit.SECONDS
                )
        );
    }
}
}
