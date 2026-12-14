package com.cdms.core.change.application;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DataIntegrityViolationException;

import com.cdms.contract.product.ProductDto;
import com.cdms.contract.product.VersionedProductDto;
import com.cdms.core.change.detection.ChangeDetectionEngine;
import com.cdms.core.change.domain.ChangeType;
import com.cdms.core.change.domain.IngestionSource;
import com.cdms.core.change.domain.ProcessingResult;
import com.cdms.core.change.domain.ProductChange;
import com.cdms.core.change.domain.ProductEvent;
import com.cdms.core.change.domain.ProductSnapshot;
import com.cdms.core.change.locking.ProductLock;
import com.cdms.core.change.persistence.ProductChangeRepository;
import com.cdms.core.change.persistence.ProductSnapshotRepository;

class TransactionalProductProcessorTest {

    private static final Instant NOW =
            Instant.parse("2026-12-13T10:00:00Z");

    private static final Instant CREATED_AT =
            NOW.minusSeconds(3600);

    private static final String HASH_A =
            "a".repeat(64);

    private static final String HASH_B =
            "b".repeat(64);

    private final ProductLock lock =
            mock(ProductLock.class);

    private final ProductSnapshotRepository snapshots =
            mock(ProductSnapshotRepository.class);

    private final ProductChangeRepository changes =
            mock(ProductChangeRepository.class);

    private final TransactionalProductProcessor processor =
            new TransactionalProductProcessor(
                    lock,
                    snapshots,
                    changes,
                    new ChangeDetectionEngine(),
                    Clock.fixed(NOW, ZoneOffset.UTC)
            );

    @Test
    void shouldInsertSnapshotAndHistoryForNewProduct() {

        when(snapshots.findById(1))
                .thenReturn(Optional.empty());

        var outcome = processor.process(
                createEvent(4, "White"),
                HASH_A
        );

        assertEquals(
                ProcessingResult.NEW,
                outcome.result()
        );

        assertNull(outcome.previousVersion());
        assertEquals(4L, outcome.currentVersion());

        var snapshotCaptor =
                ArgumentCaptor.forClass(
                        ProductSnapshot.class
                );

        var changeCaptor =
                ArgumentCaptor.forClass(
                        ProductChange.class
                );

        var ordered = inOrder(
                lock,
                snapshots,
                changes
        );

        ordered.verify(lock).acquire(1);
        ordered.verify(snapshots).findById(1);

        ordered.verify(snapshots)
                .insert(snapshotCaptor.capture());

        ordered.verify(changes)
                .insert(changeCaptor.capture());

        ProductSnapshot snapshot =
                snapshotCaptor.getValue();

        ProductChange change =
                changeCaptor.getValue();

        assertEquals(4L, snapshot.sourceVersion());
        assertEquals(HASH_A, snapshot.contentHash());
        assertEquals(NOW, snapshot.createdAt());
        assertEquals(NOW, snapshot.lastProcessedAt());

        assertEquals(ChangeType.NEW, change.changeType());
        assertNull(change.previousHash());
        assertEquals(HASH_A, change.currentHash());
    }

    @Test
    void shouldUpdateSnapshotAndInsertHistory() {

        when(snapshots.findById(1))
                .thenReturn(Optional.of(
                        createSnapshot(4, "White", HASH_A)
                ));

        var outcome = processor.process(
                createEvent(5, "Red"),
                HASH_B
        );

        assertEquals(
                ProcessingResult.UPDATED,
                outcome.result()
        );

        assertEquals(4L, outcome.previousVersion());
        assertEquals(5L, outcome.currentVersion());

        var snapshotCaptor =
                ArgumentCaptor.forClass(
                        ProductSnapshot.class
                );

        var changeCaptor =
                ArgumentCaptor.forClass(
                        ProductChange.class
                );

        verify(snapshots)
                .update(snapshotCaptor.capture());

        verify(changes)
                .insert(changeCaptor.capture());

        var snapshot = snapshotCaptor.getValue();

        var change = changeCaptor.getValue();

        assertEquals(CREATED_AT, snapshot.createdAt());
        assertEquals(NOW, snapshot.lastProcessedAt());

        assertEquals(5L, snapshot.sourceVersion());
        assertEquals("Red", snapshot.product().color());

        assertEquals(
                ChangeType.UPDATED,
                change.changeType()
        );

        assertEquals(HASH_A, change.previousHash());
        assertEquals(HASH_B, change.currentHash());

        verify(snapshots, never())
                .insert(any());
    }

    @Test
    void shouldNotPersistDuplicateEvent() {

        when(snapshots.findById(1))
                .thenReturn(Optional.of(
                        createSnapshot(6, "White", HASH_A)
                ));

        var outcome = processor.process(
                createEvent(6, "White"),
                HASH_A
        );

        assertEquals(
                ProcessingResult.DUPLICATE,
                outcome.result()
        );

        assertEquals(6L, outcome.currentVersion());

        verifyNoWrites();
    }

    @Test
    void shouldNotPersistStaleEvent() {

        when(snapshots.findById(1))
                .thenReturn(Optional.of(
                        createSnapshot(6, "White", HASH_A)
                ));

        var outcome = processor.process(
                createEvent(4, "Red"),
                HASH_B
        );

        assertEquals(
                ProcessingResult.STALE,
                outcome.result()
        );

        assertEquals(6L, outcome.currentVersion());

        verifyNoWrites();
    }

    @Test
    void shouldNotPersistConflictingEvent() {

        when(snapshots.findById(1))
                .thenReturn(Optional.of(
                        createSnapshot(6, "White", HASH_A)
                ));

        var outcome = processor.process(
                createEvent(6, "Red"),
                HASH_B
        );

        assertEquals(
                ProcessingResult.CONFLICT,
                outcome.result()
        );

        assertEquals(6L, outcome.currentVersion());

        verifyNoWrites();
    }

    @Test
    void shouldUpdateOnlySnapshotForNoChange() {

        when(snapshots.findById(1))
                .thenReturn(Optional.of(
                        createSnapshot(6, "White", HASH_A)
                ));

        var outcome = processor.process(
                createEvent(7, "White"),
                HASH_A
        );

        assertEquals(
                ProcessingResult.NO_CHANGE,
                outcome.result()
        );

        assertEquals(7L, outcome.currentVersion());

        var captor = ArgumentCaptor.forClass(
                ProductSnapshot.class
        );

        verify(snapshots).update(captor.capture());

        assertEquals(
                7L,
                captor.getValue().sourceVersion()
        );

        assertEquals(
                HASH_A,
                captor.getValue().contentHash()
        );

        verify(snapshots, never()).insert(any());

        verifyNoInteractions(changes);
    }

    @Test
    void shouldStopProcessingWhenLockAcquisitionFails() {

        doThrow(
                new CannotAcquireLockException(
                        "Lock timeout"
                )
        ).when(lock).acquire(1);

        assertThrows(
                CannotAcquireLockException.class,
                () -> processor.process(
                        createEvent(6, "White"),
                        HASH_A
                )
        );

        verifyNoInteractions(snapshots, changes);
    }

    @Test
    void shouldPropagateHistoryPersistenceFailure() {

        when(snapshots.findById(1))
                .thenReturn(Optional.empty());

        doThrow(
                new DataIntegrityViolationException(
                        "History insert failed"
                )
        ).when(changes).insert(any());

        assertThrows(
                DataIntegrityViolationException.class,
                () -> processor.process(
                        createEvent(4, "White"),
                        HASH_A
                )
        );

        verify(snapshots).insert(any());

        verify(changes).insert(any());
    }

    @Test
    void shouldNotInsertHistoryWhenSnapshotWriteFails() {

        when(snapshots.findById(1))
                .thenReturn(Optional.empty());

        doThrow(
                new DataIntegrityViolationException(
                        "Snapshot insert failed"
                )
        ).when(snapshots).insert(any());

        assertThrows(
                DataIntegrityViolationException.class,
                () -> processor.process(
                        createEvent(4, "White"),
                        HASH_A
                )
        );

        verifyNoInteractions(changes);
    }

    private void verifyNoWrites() {

        verify(snapshots, never()).insert(any());

        verify(snapshots, never()).update(any());

        verifyNoInteractions(changes);
    }

    private ProductEvent createEvent(
            long version,
            String color
    ) {

        return new ProductEvent(
                IngestionSource.WEBHOOK,
                new VersionedProductDto(
                        version,
                        NOW,
                        createProduct(color)
                ),
                NOW
        );
    }

    private ProductSnapshot createSnapshot(
            long version,
            String color,
            String hash
    ) {

        return new ProductSnapshot(
                1,
                version,
                hash,
                createProduct(color),
                CREATED_AT,
                CREATED_AT,
                CREATED_AT
        );
    }

    private ProductDto createProduct(String color) {

        return new ProductDto(
                1,
                "PHONE001",
                "PARTNER001",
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
}