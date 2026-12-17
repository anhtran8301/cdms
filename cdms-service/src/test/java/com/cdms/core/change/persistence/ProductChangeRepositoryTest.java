package com.cdms.core.change.persistence;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.cdms.contract.product.ProductDto;
import com.cdms.core.change.domain.ChangeType;
import com.cdms.core.change.domain.IngestionSource;
import com.cdms.core.change.domain.ProductChange;
import com.cdms.core.change.domain.ProductSnapshot;
import com.cdms.core.change.hashing.ProductContentHasher;

@Testcontainers
@SpringBootTest(properties = {
        "cdms.polling.enabled=false",
        "cdms.inbox.worker.enabled=false"
})
@Transactional
class ProductChangeRepositoryTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres =
            new PostgreSQLContainer<>("postgres:17");

    private static final Instant NOW =
            Instant.parse("2026-12-13T09:21:33Z");

    @Autowired
    private ProductSnapshotRepository snapshotRepository;

    @Autowired
    private ProductChangeRepository changeRepository;

    @Autowired
    private ProductContentHasher hasher;

    @Autowired
    private JdbcClient jdbcClient;

    @Test
    void shouldInsertNewChange() {

        insertSnapshot(1, 4, "White");

        ProductChange change = createNewChange(
                1, 4, "White"
        );

        changeRepository.insert(change);

        assertEquals(1, changeRepository.count());

        assertEquals(
                List.of(change),
                changeRepository.findByProductId(1)
        );
    }

    @Test
    void shouldInsertUpdatedChange() {

        insertSnapshot(1, 4, "White");

        var change = createUpdatedChange(
                1, 5, "White", "Red"
        );

        changeRepository.insert(change);

        var actual = changeRepository
                .findByProductId(1)
                .getFirst();

        assertEquals(ChangeType.UPDATED, actual.changeType());
        assertEquals(5L, actual.sourceVersion());
        assertEquals("Red", actual.product().color());

        assertNotEquals(
                actual.previousHash(),
                actual.currentHash()
        );
    }

    @Test
    void shouldRejectDuplicateProductVersion() {

        insertSnapshot(1, 4, "White");

        var change = createNewChange(
                1, 4, "White"
        );

        changeRepository.insert(change);

        var duplicate = new ProductChange(
                change.productId(),
                change.sourceVersion(),
                change.changeType(),
                IngestionSource.WEBHOOK,
                change.previousHash(),
                change.currentHash(),
                change.product(),
                change.sourceUpdatedAt(),
                change.processedAt()
        );

        assertThrows(
                DataIntegrityViolationException.class,
                () -> changeRepository.insert(duplicate)
        );
    }

    @Test
    void shouldRejectChangeWithoutSnapshot() {

        var change = createNewChange(
                999, 4, "White"
        );

        assertThrows(
                DataIntegrityViolationException.class,
                () -> changeRepository.insert(change)
        );
    }

    @Test
    void shouldReturnHistoryOrderedByVersion() {

        insertSnapshot(1, 6, "White");

        changeRepository.insert(
                createUpdatedChange(
                        1, 6, "Red", "White"
                )
        );

        changeRepository.insert(
                createNewChange(
                        1, 4, "White"
                )
        );

        changeRepository.insert(
                createUpdatedChange(
                        1, 5, "White", "Red"
                )
        );

        var versions = changeRepository
                .findByProductId(1)
                .stream()
                .map(ProductChange::sourceVersion)
                .toList();

        assertEquals(
                List.of(4L, 5L, 6L),
                versions
        );

        assertEquals(
                3,
                changeRepository.countByProductId(1)
        );
    }

    @Test
    void shouldRejectInvalidHashAtDatabaseLevel() {

        insertSnapshot(1, 4, "White");

        assertThrows(
                DataIntegrityViolationException.class,
                () -> jdbcClient.sql("""
                        UPDATE product_snapshots
                        SET content_hash = 'invalid-hash'
                        WHERE product_id = 1
                        """)
                        .update()
        );
    }

    @Test
    void shouldRejectInvalidHashTransition() {

        insertSnapshot(1, 4, "White");

        String hash = hasher.hash(
                createProduct(1, "White")
        );

        assertThrows(
                DataIntegrityViolationException.class,
                () -> jdbcClient.sql("""
                        INSERT INTO product_changes (
                            product_id,
                            source_version,
                            change_type,
                            ingestion_source,
                            previous_hash,
                            current_hash,
                            payload,
                            source_updated_at,
                            processed_at
                        )
                        VALUES (
                            1,
                            5,
                            'UPDATED',
                            'WEBHOOK',
                            :hash,
                            :hash,
                            '{}'::jsonb,
                            NOW(),
                            NOW()
                        )
                        """)
                        .param("hash", hash)
                        .update()
        );
    }

    private void insertSnapshot(
            int productId,
            long version,
            String color
    ) {

        ProductDto product = createProduct(
                productId, color
        );

        snapshotRepository.insert(
                new ProductSnapshot(
                        productId,
                        version,
                        hasher.hash(product),
                        product,
                        NOW,
                        NOW,
                        NOW
                )
        );
    }

    private ProductChange createNewChange(
            int productId,
            long version,
            String color
    ) {

        ProductDto product = createProduct(
                productId, color
        );

        return new ProductChange(
                productId,
                version,
                ChangeType.NEW,
                IngestionSource.SCHEDULER,
                null,
                hasher.hash(product),
                product,
                NOW,
                NOW
        );
    }

    private ProductChange createUpdatedChange(
            int productId,
            long version,
            String previousColor,
            String currentColor
    ) {

        ProductDto previous = createProduct(
                productId, previousColor
        );

        ProductDto current = createProduct(
                productId, currentColor
        );

        return new ProductChange(
                productId,
                version,
                ChangeType.UPDATED,
                IngestionSource.WEBHOOK,
                hasher.hash(previous),
                hasher.hash(current),
                current,
                NOW,
                NOW
        );
    }

    private ProductDto createProduct(
            int productId,
            String color
    ) {

        return new ProductDto(
                productId,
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