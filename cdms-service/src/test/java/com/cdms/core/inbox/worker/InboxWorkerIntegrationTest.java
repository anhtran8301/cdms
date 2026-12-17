
package com.cdms.core.inbox.worker;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.function.BooleanSupplier;

import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.cdms.contract.product.ProductDto;
import com.cdms.contract.product.VersionedProductDto;
import com.cdms.core.change.domain.IngestionSource;
import com.cdms.core.change.domain.ProcessingResult;
import com.cdms.core.change.domain.ProductEvent;
import com.cdms.core.change.persistence.ProductChangeRepository;
import com.cdms.core.change.persistence.ProductSnapshotRepository;
import com.cdms.core.inbox.application.InboxSubmissionService;
import com.cdms.core.inbox.domain.InboxStatus;
import com.cdms.core.inbox.persistence.InboxRepository;

@SpringBootTest(properties = {

        "cdms.polling.enabled=false",

        "cdms.inbox.worker.enabled=true",
        "cdms.inbox.worker.worker-count=4",
        "cdms.inbox.worker.initial-delay=0ms",
        "cdms.inbox.worker.poll-interval=50ms",
        "cdms.inbox.worker.max-events-per-cycle=10",
        "cdms.inbox.worker.shutdown-timeout=10s"

})
@Testcontainers
class InboxWorkerIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres =
            new PostgreSQLContainer<>("postgres:17");

    private static final Instant NOW =
            Instant.parse("2026-12-17T03:00:00Z");

    @Autowired
    private InboxWorkerManager workerManager;

    @Autowired
    private InboxSubmissionService submissionService;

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

    @BeforeEach
    void setUp() throws Exception {

        workerManager.stop();

        assertTestDatabase();

        removeFailureConstraint();

        jdbcClient.sql("""
                TRUNCATE TABLE
                    product_event_inbox,
                    product_changes,
                    product_snapshots
                RESTART IDENTITY
                """).update();

        workerManager.start();
    }

    @AfterEach
    void cleanUp() throws Exception {

        workerManager.stop();

        assertTestDatabase();

        removeFailureConstraint();
    }

    // IT01
    @Test
    void shouldAutomaticallyProcessAllSubmittedEvents()
            throws Exception {

        int eventCount = 50;

        for (int i = 1; i <= eventCount; i++) {

            submissionService.submit(
                    event(i, 1, "White",
                            IngestionSource.WEBHOOK)
            );
        }

        awaitCompleted(eventCount);

        assertEquals(
                eventCount,
                inboxRepository.count()
        );

        assertEquals(
                eventCount,
                snapshotRepository.count()
        );

        assertEquals(
                eventCount,
                changeRepository.count()
        );

        assertEquals(
                0L,
                countByStatus("PROCESSING")
        );

        assertEquals(
                0L,
                countByStatus("PENDING")
        );
    }

    // IT02
    @Test
    void shouldPreserveLatestVersionAcrossWorkers()
            throws Exception {

        int versionCount = 20;

        var versions = new ArrayList<Integer>();

        for (int i = 1; i <= versionCount; i++) {
            versions.add(i);
        }

        Collections.shuffle(
                versions,
                new Random(42)
        );

        for (int version : versions) {

            submissionService.submit(
                    event(
                            1,
                            version,
                            "Color-" + version,
                            IngestionSource.SCHEDULER
                    )
            );
        }

        awaitCompleted(versionCount);

        var snapshot = snapshotRepository
                .findById(1)
                .orElseThrow();

        assertEquals(
                versionCount,
                snapshot.sourceVersion()
        );

        assertEquals(
                "Color-20",
                snapshot.product().color()
        );

        assertEquals(
                1L,
                snapshotRepository.count()
        );

        var changes = changeRepository
                .findByProductId(1);

        assertFalse(changes.isEmpty());

        assertTrue(
                changes.size() <= versionCount
        );

        assertEquals(
                versionCount,
                changes.getLast().sourceVersion()
        );

        for (int i = 1; i < changes.size(); i++) {

            assertTrue(
                    changes.get(i).sourceVersion()
                            > changes.get(i - 1)
                                    .sourceVersion()
            );

            assertEquals(
                    changes.get(i - 1).currentHash(),
                    changes.get(i).previousHash()
            );
        }

        assertEquals(
                changes.getLast().currentHash(),
                snapshot.contentHash()
        );

        assertEquals(
                0L,
                countDuplicateHistoryRecords()
        );
    }

    // IT03
    @Test
    void shouldDeduplicateSubmissionsWhileWorkersAreActive()
            throws Exception {

        var ids = new ArrayList<Long>();

        for (int i = 0; i < 100; i++) {

            var source =
                    IngestionSource.values()[
                            i % IngestionSource.values().length
                    ];

            var submission = submissionService.submit(
                    event(1, 1, "White", source)
            );

            ids.add(submission.inboxId());
        }

        awaitCompleted(1);

        assertEquals(
                1L,
                ids.stream().distinct().count()
        );

        assertEquals(1L, inboxRepository.count());
        assertEquals(1L, snapshotRepository.count());
        assertEquals(1L, changeRepository.count());

        var stored = inboxRepository
                .findById(ids.getFirst())
                .orElseThrow();

        assertEquals(
                InboxStatus.COMPLETED,
                stored.status()
        );

        assertEquals(
                ProcessingResult.NEW,
                stored.processingResult()
        );
    }

    // IT04
    @Test
    void shouldProcessNewEventsAfterIdlePeriod()
            throws Exception {

        assertEquals(
                0L,
                inboxRepository.count()
        );

        // Allow multiple empty polling cycles.
        Thread.sleep(200);

        submissionService.submit(
                event(1, 1, "White",
                        IngestionSource.EXCEL)
        );

        awaitCompleted(1);

        assertEquals(
                1L,
                snapshotRepository.count()
        );

        Thread.sleep(200);

        submissionService.submit(
                event(1, 2, "Green",
                        IngestionSource.WEBHOOK)
        );

        awaitCompleted(2);

        var snapshot = snapshotRepository
                .findById(1)
                .orElseThrow();

        assertEquals(2L, snapshot.sourceVersion());

        assertEquals(
                "Green",
                snapshot.product().color()
        );

        assertEquals(
                2L,
                changeRepository.count()
        );
    }

    // IT05
    @Test
    void shouldRecoverAfterTemporaryProcessingFailure()
            throws Exception {

        workerManager.stop();

        jdbcClient.sql("""
                ALTER TABLE product_changes
                ADD CONSTRAINT test_worker_reject_history
                CHECK (FALSE) NOT VALID
                """).update();

        long id = submissionService.submit(
                event(1, 1, "White",
                        IngestionSource.WEBHOOK)
        ).inboxId();

        // PostgreSQL sequence increments are not rolled
        // back. Observe a history INSERT attempt through
        // the history identity sequence.
        long initialSequenceValue = historySequenceValue();

        boolean initialSequenceCalled = historySequenceCalled();

        workerManager.start();

        awaitCondition(
                () -> historySequenceValue()
                        > initialSequenceValue

                        || (!initialSequenceCalled
                            && historySequenceCalled()),

                Duration.ofSeconds(15),
                "Worker did not attempt history insertion"
        );

        workerManager.stop();

        var pending = inboxRepository
                .findById(id)
                .orElseThrow();

        assertEquals(
                InboxStatus.PENDING,
                pending.status()
        );

        assertEquals(
                0L,
                snapshotRepository.count()
        );

        assertEquals(
                0L,
                changeRepository.count()
        );

        removeFailureConstraint();

        workerManager.start();

        awaitCompleted(1);

        assertEquals(
                InboxStatus.COMPLETED,

                inboxRepository.findById(id)
                        .orElseThrow()
                        .status()
        );

        assertEquals(
                1L,
                snapshotRepository.count()
        );

        assertEquals(
                1L,
                changeRepository.count()
        );
    }

    private ProductEvent event(
            int productId,
            long version,
            String color,
            IngestionSource source
    ) {

        return new ProductEvent(
                source,

                new VersionedProductDto(
                        version,
                        NOW.plusSeconds(version),

                        new ProductDto(
                                productId,
                                "SKU-" + productId,
                                "PARTNER-" + productId,
                                "Worker Test Product",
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

    private void awaitCompleted(long expected)
            throws InterruptedException {

        awaitCondition(
                () -> countByStatus("COMPLETED")
                        == expected,

                Duration.ofSeconds(20),

                "Expected " + expected
                        + " completed inbox events"
        );
    }

    private void awaitCondition(
            BooleanSupplier condition,
            Duration timeout,
            String failureMessage
    ) throws InterruptedException {

        long deadline =
                System.nanoTime() + timeout.toNanos();

        while (System.nanoTime() < deadline) {

            if (condition.getAsBoolean()) {

                return;
            }

            Thread.sleep(25);
        }

        assertTrue(
                condition.getAsBoolean(),
                failureMessage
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

    private long countDuplicateHistoryRecords() {

        return jdbcClient.sql("""
                SELECT COUNT(*)
                FROM (
                    SELECT product_id, source_version
                    FROM product_changes
                    GROUP BY product_id, source_version
                    HAVING COUNT(*) > 1
                ) duplicates
                """)
                .query(Long.class)
                .single();
    }

    private long historySequenceValue() {

        return jdbcClient.sql("""
                SELECT last_value
                FROM product_changes_id_seq
                """)
                .query(Long.class)
                .single();
    }

    private boolean historySequenceCalled() {

        return jdbcClient.sql("""
                SELECT is_called
                FROM product_changes_id_seq
                """)
                .query(Boolean.class)
                .single();
    }

    private void removeFailureConstraint() {

        jdbcClient.sql("""
                ALTER TABLE product_changes
                DROP CONSTRAINT IF EXISTS
                    test_worker_reject_history
                """).update();
    }

    private void assertTestDatabase()
            throws Exception {

        assertTrue(postgres.isRunning());

        try (var connection = dataSource.getConnection()) {

            assertEquals(
                    postgres.getJdbcUrl(),
                    connection.getMetaData().getURL(),

                    "Refusing to modify non-test database"
            );
        }
    }
}
