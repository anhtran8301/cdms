package com.cdms.core.change.query;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Test;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.cdms.core.change.domain.ChangeType;
import com.cdms.core.change.domain.IngestionSource;
import com.cdms.core.change.domain.ProductChange;
import com.cdms.core.change.domain.ProductSnapshot;
import com.cdms.core.change.persistence.ProductSnapshotRepository;

class ProductQueryServiceTest {

    private final ProductQueryRepository queryRepository =
            mock(ProductQueryRepository.class);

    private final ProductSnapshotRepository snapshotRepository =
            mock(ProductSnapshotRepository.class);

    private final ProductQueryService service =
            new ProductQueryService(
                    queryRepository,
                    snapshotRepository
            );

    @Test
    void shouldReturnExistingSnapshot() {

        var snapshot = mock(ProductSnapshot.class);

        when(snapshotRepository.findById(1))
                .thenReturn(Optional.of(snapshot));

        assertSame(snapshot, service.getSnapshot(1));
    }

    @Test
    void shouldRejectMissingSnapshot() {

        when(snapshotRepository.findById(1))
                .thenReturn(Optional.empty());

        assertThrows(
                ProductSnapshotNotFoundException.class,
                () -> service.getSnapshot(1)
        );
    }

    @Test
    void shouldRejectInvalidProductId() {

        assertThrows(
                IllegalArgumentException.class,
                () -> service.getSnapshot(0)
        );

        verifyNoInteractions(snapshotRepository);
    }

    @Test
    void shouldReturnPaginatedSnapshots() {

        var query = new PageQuery(0, 2);

        when(queryRepository.findSnapshots(query))
                .thenReturn(List.of(
                        mock(ProductSnapshot.class),
                        mock(ProductSnapshot.class),
                        mock(ProductSnapshot.class)
                ));

        var result = service.getSnapshots(query);

        assertEquals(2, result.items().size());
        assertTrue(result.hasNext());
    }

    @Test
    void shouldReturnFilteredChanges() {

        var query = new ChangeHistoryQuery(
                1,
                ChangeType.UPDATED,
                IngestionSource.EXCEL,
                new PageQuery(0, 20)
        );

        when(queryRepository.findChanges(query))
                .thenReturn(List.of(
                        mock(ProductChange.class)
                ));

        var result = service.getChanges(query);

        assertEquals(1, result.items().size());
        assertFalse(result.hasNext());

        verify(queryRepository).findChanges(query);
    }

    @Test
    void shouldRejectHistoryForMissingProduct() {

        var query = new ChangeHistoryQuery(
                999999,
                null,
                null,
                new PageQuery(0, 20)
        );

        when(snapshotRepository.findById(999999))
                .thenReturn(Optional.empty());

        assertThrows(
                ProductSnapshotNotFoundException.class,
                () -> service.getProductChanges(query)
        );

        verifyNoInteractions(queryRepository);
    }

    @Test
    void shouldReturnExistingProductHistory() {

        var query = new ChangeHistoryQuery(
                1,
                null,
                null,
                new PageQuery(0, 20)
        );

        when(snapshotRepository.findById(1))
                .thenReturn(Optional.of(
                        mock(ProductSnapshot.class)
                ));

        when(queryRepository.findChanges(query))
                .thenReturn(List.of(
                        mock(ProductChange.class)
                ));

        var result = service.getProductChanges(query);

        assertEquals(1, result.items().size());

        verify(queryRepository).findChanges(query);
    }
}