package com.cdms.core.change.persistence;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DataRetrievalFailureException;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.cdms.contract.product.ProductCategoryDto;
import com.cdms.contract.product.ProductDto;
import com.cdms.core.change.domain.ProductSnapshot;
import com.cdms.core.change.hashing.ProductContentHasher;

@Testcontainers
@SpringBootTest(properties = {
        "cdms.polling.enabled=false",
        "cdms.inbox.worker.enabled=false"
})
@Transactional
class ProductSnapshotRepositoryTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres =
            new PostgreSQLContainer<>("postgres:17");

    private static final Instant NOW =
            Instant.parse("2026-12-13T09:21:33Z");

    @Autowired
    private ProductSnapshotRepository repository;

    @Autowired
    private ProductContentHasher hasher;

    @Test
    void shouldInsertSnapshot() {

        repository.insert(
                createSnapshot(1, 4, "White")
        );

        assertEquals(1, repository.count());
    }

    @Test
    void shouldFindExistingSnapshot() {

        var expected = createSnapshot(1, 4, "White");

        repository.insert(expected);

        var actual = repository.findById(1)
                .orElseThrow();

        assertEquals(1, actual.productId());
        assertEquals(4L, actual.sourceVersion());
        assertEquals("White", actual.product().color());

        assertEquals(
                expected.contentHash(),
                actual.contentHash()
        );
    }

    @Test
    void shouldReturnEmptyForMissingSnapshot() {

        assertTrue(
                repository.findById(999).isEmpty()
        );
    }

    @Test
    void shouldUpdateExistingSnapshot() {

        repository.insert(
                createSnapshot(1, 4, "White")
        );

        repository.update(
                createSnapshot(1, 5, "Red")
        );

        var actual = repository.findById(1)
                .orElseThrow();

        assertEquals(5L, actual.sourceVersion());
        assertEquals("Red", actual.product().color());
        assertEquals(1, repository.count());
    }

    @Test
    void shouldRejectDuplicateSnapshotId() {

        var snapshot = createSnapshot(1, 4, "White");

        repository.insert(snapshot);

        assertThrows(
                DataIntegrityViolationException.class,
                () -> repository.insert(snapshot)
        );
    }

    @Test
    void shouldPreserveJsonPayloadAndTimestamps() {

        var expected = createSnapshot(1, 4, "White");

        repository.insert(expected);

        var actual = repository.findById(1)
                .orElseThrow();

        assertEquals(expected, actual);
    }

    @Test
    void shouldPreserveCreatedAtDuringUpdate() {

        var original = createSnapshot(1, 4, "White");

        repository.insert(original);

        var updated = createSnapshot(1, 5, "Red");

        Instant later = NOW.plusSeconds(60);

        repository.update(
                new ProductSnapshot(
                        updated.productId(),
                        updated.sourceVersion(),
                        updated.contentHash(),
                        updated.product(),
                        later,
                        later,
                        later
                )
        );

        var actual = repository.findById(1)
                .orElseThrow();

        assertEquals(NOW, actual.createdAt());
        assertEquals(later, actual.lastProcessedAt());
        assertEquals(later, actual.sourceUpdatedAt());
    }

    @Test
    void shouldRejectStaleSnapshotUpdate() {

        repository.insert(
                createSnapshot(1, 6, "White")
        );

        assertThrows(
                DataRetrievalFailureException.class,
                () -> repository.update(
                        createSnapshot(1, 5, "Red")
                )
        );

        var actual = repository.findById(1)
                .orElseThrow();

        assertEquals(6L, actual.sourceVersion());
        assertEquals("White", actual.product().color());
    }

    private ProductSnapshot createSnapshot(
            int productId,
            long version,
            String color
    ) {

        ProductDto product = new ProductDto(
                productId,
                "PHONE001",
                "PARTNER001",
                "iPhone 15",
                "Single",
                true,
                false,
                color,
                null,
                "Điện thoại thông minh",
                true,
                List.of("PCS", "BOX"),
                List.of(
                        new ProductCategoryDto(
                                "PHONE",
                                "Smartphones"
                        )
                )
        );

        return new ProductSnapshot(
                productId,
                version,
                hasher.hash(product),
                product,
                NOW,
                NOW,
                NOW
        );
    }
}