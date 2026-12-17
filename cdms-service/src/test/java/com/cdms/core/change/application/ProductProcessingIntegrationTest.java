package com.cdms.core.change.application;

import java.io.InputStream;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.cdms.contract.product.ProductDto;
import com.cdms.contract.product.VersionedProductDto;
import com.cdms.core.change.domain.IngestionSource;
import com.cdms.core.change.domain.ProcessingOutcome;
import com.cdms.core.change.domain.ProcessingResult;
import com.cdms.core.change.domain.ProductChange;
import com.cdms.core.change.domain.ProductEvent;
import com.cdms.core.change.domain.ProductSnapshot;
import com.cdms.core.change.hashing.ProductContentHasher;
import com.cdms.core.change.persistence.ProductChangeRepository;
import com.cdms.core.change.persistence.ProductSnapshotRepository;
import com.fasterxml.jackson.databind.ObjectMapper;

@Testcontainers
@SpringBootTest(properties = {
        "cdms.polling.enabled=false",
        "cdms.inbox.worker.enabled=false"
})
class ProductProcessingIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres =
            new PostgreSQLContainer<>("postgres:17");

    private static final Instant NOW =
            Instant.parse("2026-12-13T10:00:00Z");

    @Autowired
    private ProductProcessingService service;

    @Autowired
    private ProductSnapshotRepository snapshots;

    @Autowired
    private ProductChangeRepository changes;

    @Autowired
    private ProductContentHasher hasher;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcClient jdbcClient;

    @BeforeEach
    void cleanDatabase() {

        jdbcClient.sql("""
                ALTER TABLE product_changes
                DROP CONSTRAINT IF EXISTS
                    test_reject_change
                """)
                .update();

        jdbcClient.sql("""
                TRUNCATE TABLE
                    product_changes,
                    product_snapshots
                RESTART IDENTITY
                """)
                .update();
    }

    private ProductDto createProduct(
            int productId,
            String color
    ) {

        return new ProductDto(
                productId,
                "PHONE-" + productId,
                "PARTNER-" + productId,
                "iPhone 15",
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
    }

    private ProductEvent createEvent(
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
                        createProduct(productId, color)
                ),
                NOW.plusSeconds(100)
        );
    }

    private ProductEvent readFixture(
            String filename,
            IngestionSource source
    ) throws Exception {

        String path =
                "/fixtures/products/" + filename;

        try (InputStream input =
                    getClass().getResourceAsStream(path)) {

            assertNotNull(
                    input,
                    "Missing fixture: " + path
            );

            VersionedProductDto data =
                    objectMapper.readValue(
                            input,
                            VersionedProductDto.class
                    );

            return new ProductEvent(
                    source,
                    data,
                    NOW
            );
        }
    }

    private ProductSnapshot findSnapshot(int productId) {

        return snapshots.findById(productId)
                .orElseThrow();
    }

    private void assertDatabaseState(
            long expectedSnapshots,
            long expectedChanges
    ) {

        assertEquals(
                expectedSnapshots,
                snapshots.count()
        );

        assertEquals(
                expectedChanges,
                changes.count()
        );
    }

    @Test
void shouldProcessNewProductExactlyOnce() {

    var event = createEvent(
            1, 4, "White",
            IngestionSource.SCHEDULER
    );

    var outcome = service.process(event);

    assertEquals(
            ProcessingResult.NEW,
            outcome.result()
    );

    assertNull(outcome.previousVersion());

    assertEquals(4L, outcome.currentVersion());

    var snapshot = findSnapshot(1);

    assertEquals(4L, snapshot.sourceVersion());

    assertEquals(
            "White",
            snapshot.product().color()
    );

    assertEquals(
            hasher.hash(event.data().product()),
            snapshot.contentHash()
    );

    assertDatabaseState(1, 1);
}

@Test
void shouldIgnoreRepeatedIdenticalEvents() {

    var event = createEvent(
            1, 4, "White",
            IngestionSource.WEBHOOK
    );

    assertEquals(
            ProcessingResult.NEW,
            service.process(event).result()
    );

    var original = findSnapshot(1);

    for (int i = 0; i < 10; i++) {

        assertEquals(
                ProcessingResult.DUPLICATE,
                service.process(event).result()
        );
    }

    assertEquals(original, findSnapshot(1));

    assertDatabaseState(1, 1);
}

@Test
void shouldUpdateProductAndAppendHistory() {

    service.process(createEvent(
            1, 4, "White",
            IngestionSource.SCHEDULER
    ));

    var original = findSnapshot(1);

    var outcome = service.process(createEvent(
            1, 5, "Red",
            IngestionSource.WEBHOOK
    ));

    assertEquals(
            ProcessingResult.UPDATED,
            outcome.result()
    );

    assertEquals(4L, outcome.previousVersion());

    assertEquals(5L, outcome.currentVersion());

    var updated = findSnapshot(1);

    assertEquals(5L, updated.sourceVersion());

    assertEquals("Red", updated.product().color());

    assertEquals(
            original.createdAt(),
            updated.createdAt()
    );

    assertNotEquals(
            original.contentHash(),
            updated.contentHash()
    );

    assertDatabaseState(1, 2);

    var history = changes.findByProductId(1);

    assertEquals(
            original.contentHash(),
            history.getLast().previousHash()
    );

    assertEquals(
            updated.contentHash(),
            history.getLast().currentHash()
    );
}

@Test
void shouldRejectOlderProductVersion() {

    service.process(createEvent(
            1, 6, "White",
            IngestionSource.SCHEDULER
    ));

    var original = findSnapshot(1);

    var outcome = service.process(createEvent(
            1, 4, "Red",
            IngestionSource.EXCEL
    ));

    assertEquals(
            ProcessingResult.STALE,
            outcome.result()
    );

    assertEquals(6L, outcome.currentVersion());

    assertEquals(original, findSnapshot(1));

    assertDatabaseState(1, 1);
}

@Test
void shouldRejectConflictingContentForSameVersion() {

    service.process(createEvent(
            1, 6, "White",
            IngestionSource.SCHEDULER
    ));

    var original = findSnapshot(1);

    var outcome = service.process(createEvent(
            1, 6, "Red",
            IngestionSource.WEBHOOK
    ));

    assertEquals(
            ProcessingResult.CONFLICT,
            outcome.result()
    );

    assertEquals(original, findSnapshot(1));

    assertDatabaseState(1, 1);
}

@Test
void shouldAdvanceVersionWithoutCreatingHistory() {

    service.process(createEvent(
            1, 6, "White",
            IngestionSource.SCHEDULER
    ));

    var original = findSnapshot(1);

    var outcome = service.process(createEvent(
            1, 7, "White",
            IngestionSource.WEBHOOK
    ));

    assertEquals(
            ProcessingResult.NO_CHANGE,
            outcome.result()
    );

    var updated = findSnapshot(1);

    assertEquals(7L, updated.sourceVersion());

    assertEquals(
            original.contentHash(),
            updated.contentHash()
    );

    assertEquals(
            original.createdAt(),
            updated.createdAt()
    );

    assertDatabaseState(1, 1);

    var stale = service.process(createEvent(
            1, 6, "Red",
            IngestionSource.EXCEL
    ));

    assertEquals(
            ProcessingResult.STALE,
            stale.result()
    );

    assertEquals(7L, findSnapshot(1).sourceVersion());

    assertDatabaseState(1, 1);
}

@Test
void shouldRecordRevertedContentAsNewBusinessChange()
        throws Exception {

    var version4 = readFixture(
            "product-v4.json",
            IngestionSource.SCHEDULER
    );

    var version5 = readFixture(
            "product-v5.json",
            IngestionSource.WEBHOOK
    );

    var version6 = readFixture(
            "product-v6.json",
            IngestionSource.EXCEL
    );

    assertEquals(
            ProcessingResult.NEW,
            service.process(version4).result()
    );

    assertEquals(
            ProcessingResult.UPDATED,
            service.process(version5).result()
    );

    assertEquals(
            ProcessingResult.UPDATED,
            service.process(version6).result()
    );

    var history = changes.findByProductId(1);

    assertEquals(
            List.of(4L, 5L, 6L),
            history.stream()
                    .map(ProductChange::sourceVersion)
                    .toList()
    );

    assertEquals(
            history.getFirst().currentHash(),
            history.getLast().currentHash()
    );

    assertNotEquals(
            history.get(1).currentHash(),
            history.getLast().currentHash()
    );

    assertEquals(
            history.get(1).currentHash(),
            history.getLast().previousHash()
    );

    var latest = findSnapshot(1);

    assertEquals(6L, latest.sourceVersion());

    assertEquals(
            "White",
            latest.product().color()
    );

    assertDatabaseState(1, 3);

    assertEquals(
            ProcessingResult.STALE,
            service.process(version4).result()
    );

    assertEquals(
            ProcessingResult.DUPLICATE,
            service.process(version6).result()
    );

    assertDatabaseState(1, 3);
}

@Test
void shouldDeduplicateAcrossAllIngestionSources() {

    for (IngestionSource source
            : IngestionSource.values()) {

        var event = createEvent(
                1, 6, "White", source
        );

        var outcome = service.process(event);

        ProcessingResult expected =
                source == IngestionSource.SCHEDULER
                        ? ProcessingResult.NEW
                        : ProcessingResult.DUPLICATE;

        assertEquals(
                expected,
                outcome.result()
        );
    }

    assertDatabaseState(1, 1);
}

private List<ProcessingOutcome> processConcurrently(
        List<ProductEvent> events
) throws Exception {

    var executor =
            Executors.newFixedThreadPool(8);

    var start = new CountDownLatch(1);

    var futures =
            new ArrayList<Future<ProcessingOutcome>>();

    try {

        for (ProductEvent event : events) {

            futures.add(executor.submit(() -> {

                if (!start.await(
                        10,
                        TimeUnit.SECONDS
                )) {

                    throw new IllegalStateException(
                            "Concurrent test start timeout"
                    );
                }

                return service.process(event);
            }));
        }

        start.countDown();

        var outcomes =
                new ArrayList<ProcessingOutcome>();

        for (Future<ProcessingOutcome> future
                : futures) {

            outcomes.add(
                    future.get(
                            30,
                            TimeUnit.SECONDS
                    )
            );
        }

        return outcomes;

    } finally {

        start.countDown();

        executor.shutdownNow();

        assertTrue(
                executor.awaitTermination(
                        10,
                        TimeUnit.SECONDS
                ),
                "Executor did not terminate"
        );
    }
}

@Test
void shouldProcess100ConcurrentIdenticalEventsExactlyOnce()
        throws Exception {

    var events = new ArrayList<ProductEvent>();

    IngestionSource[] sources =
            IngestionSource.values();

    for (int i = 0; i < 100; i++) {

        events.add(createEvent(
                1,
                6,
                "White",
                sources[i % sources.length]
        ));
    }

    var outcomes =
            processConcurrently(events);

    long newCount = outcomes.stream()
            .filter(outcome ->
                    outcome.result()
                            == ProcessingResult.NEW
            )
            .count();

    long duplicateCount = outcomes.stream()
            .filter(outcome ->
                    outcome.result()
                            == ProcessingResult.DUPLICATE
            )
            .count();

    assertEquals(100, outcomes.size());

    assertEquals(1L, newCount);

    assertEquals(99L, duplicateCount);

    assertDatabaseState(1, 1);

    assertEquals(
            6L,
            findSnapshot(1).sourceVersion()
    );
}

@Test
void shouldPreserveHighestVersionUnderConcurrency()
        throws Exception {

    var events = new ArrayList<ProductEvent>();

    for (int version = 1; version <= 20; version++) {

        events.add(createEvent(
                1,
                version,
                "COLOR-" + version,
                IngestionSource.WEBHOOK
        ));
    }

    java.util.Collections.shuffle(
            events,
            new java.util.Random(42)
    );

    var outcomes =
            processConcurrently(events);

    assertEquals(20, outcomes.size());

    var latest = findSnapshot(1);

    assertEquals(20L, latest.sourceVersion());

    assertEquals(
            "COLOR-20",
            latest.product().color()
    );

    assertEquals(1, snapshots.count());

    var history = changes.findByProductId(1);

    assertFalse(history.isEmpty());

    assertEquals(
            20L,
            history.getLast().sourceVersion()
    );

    for (int i = 1; i < history.size(); i++) {

        var previous = history.get(i - 1);

        var current = history.get(i);

        assertTrue(
                current.sourceVersion()
                        > previous.sourceVersion()
        );

        assertEquals(
                previous.currentHash(),
                current.previousHash()
        );
    }

    long accepted = outcomes.stream()
            .filter(outcome ->
                    outcome.result() == ProcessingResult.NEW
                    || outcome.result() == ProcessingResult.UPDATED
            )
            .count();

    assertEquals(
            accepted,
            history.size()
    );
}

@Test
void shouldProcessDifferentProductsConcurrently()
        throws Exception {

    var events = new ArrayList<ProductEvent>();

    for (int productId = 1;
         productId <= 50;
         productId++) {

        events.add(createEvent(
                productId,
                1,
                "White",
                IngestionSource.SCHEDULER
        ));
    }

    var outcomes =
            processConcurrently(events);

    assertEquals(50, outcomes.size());

    assertTrue(
            outcomes.stream().allMatch(
                    outcome -> outcome.result()
                            == ProcessingResult.NEW
            )
    );

    assertDatabaseState(50, 50);

    for (int productId = 1;
         productId <= 50;
         productId++) {

        assertEquals(
                1L,
                findSnapshot(productId).sourceVersion()
        );

        assertEquals(
                1L,
                changes.countByProductId(productId)
        );
    }
}

private void enableHistoryFailure() {

    jdbcClient.sql("""
            ALTER TABLE product_changes
            ADD CONSTRAINT test_reject_change
            CHECK (false) NOT VALID
            """)
            .update();
}

private void disableHistoryFailure() {

    jdbcClient.sql("""
            ALTER TABLE product_changes
            DROP CONSTRAINT IF EXISTS
                test_reject_change
            """)
            .update();
}

@Test
void shouldRollbackNewSnapshotWhenHistoryInsertFails() {

    var event = createEvent(
            1,
            4,
            "White",
            IngestionSource.WEBHOOK
    );

    enableHistoryFailure();

    try {

        assertThrows(
                DataIntegrityViolationException.class,
                () -> service.process(event)
        );

        assertTrue(
                snapshots.findById(1).isEmpty()
        );

        assertDatabaseState(0, 0);

    } finally {

        disableHistoryFailure();
    }
}

@Test
void shouldPreservePreviousSnapshotWhenUpdateHistoryFails() {

    service.process(createEvent(
            1,
            4,
            "White",
            IngestionSource.SCHEDULER
    ));

    var original = findSnapshot(1);

    var originalHistory =
            changes.findByProductId(1);

    enableHistoryFailure();

    try {

        assertThrows(
                DataIntegrityViolationException.class,
                () -> service.process(createEvent(
                        1,
                        5,
                        "Red",
                        IngestionSource.WEBHOOK
                ))
        );

        var current = findSnapshot(1);

        assertEquals(original, current);

        assertEquals(4L, current.sourceVersion());

        assertEquals(
                "White",
                current.product().color()
        );

        assertEquals(
                originalHistory,
                changes.findByProductId(1)
        );

        assertDatabaseState(1, 1);

    } finally {

        disableHistoryFailure();
    }
}

@Test
void shouldProcessSuccessfullyAfterPreviousRollback() {

    var event = createEvent(
            1,
            6,
            "White",
            IngestionSource.WEBHOOK
    );

    enableHistoryFailure();

    try {

        assertThrows(
                DataIntegrityViolationException.class,
                () -> service.process(event)
        );

        assertDatabaseState(0, 0);

    } finally {

        disableHistoryFailure();
    }

    var retry = service.process(event);

    assertEquals(
            ProcessingResult.NEW,
            retry.result()
    );

    assertDatabaseState(1, 1);

    assertEquals(
            ProcessingResult.DUPLICATE,
            service.process(event).result()
    );

    assertDatabaseState(1, 1);
}
}