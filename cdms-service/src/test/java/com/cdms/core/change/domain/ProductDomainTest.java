package com.cdms.core.change.domain;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import org.junit.jupiter.api.Test;

import com.cdms.contract.product.ProductDto;
import com.cdms.contract.product.VersionedProductDto;

class ProductDomainTest {

    private static final Instant NOW =
            Instant.parse("2026-12-13T09:21:33Z");

    private static final String HASH_A = "a".repeat(64);

    private static final String HASH_B = "b".repeat(64);

    @Test
    void shouldExposeEventIdentityAndVersion() {

        ProductEvent event = new ProductEvent(
                IngestionSource.WEBHOOK,
                new VersionedProductDto(
                        6L,
                        NOW,
                        createProduct()
                ),
                NOW
        );

        assertEquals(1, event.productId());
        assertEquals(6L, event.sourceVersion());
    }

    @Test
    void shouldRejectInvalidEventVersion() {

        assertThrows(
                IllegalArgumentException.class,
                () -> new ProductEvent(
                        IngestionSource.SCHEDULER,
                        new VersionedProductDto(
                                0L,
                                NOW,
                                createProduct()
                        ),
                        NOW
                )
        );
    }

    @Test
    void shouldRejectInvalidSnapshotHash() {

        assertThrows(
                IllegalArgumentException.class,
                () -> new ProductSnapshot(
                        1,
                        6,
                        "invalid-hash",
                        createProduct(),
                        NOW,
                        NOW,
                        NOW
                )
        );
    }

    @Test
    void shouldRejectSnapshotIdentityMismatch() {

        assertThrows(
                IllegalArgumentException.class,
                () -> new ProductSnapshot(
                        999,
                        6,
                        HASH_A,
                        createProduct(),
                        NOW,
                        NOW,
                        NOW
                )
        );
    }

    @Test
    void shouldAcceptNewChangeWithoutPreviousHash() {

        ProductChange change = new ProductChange(
                1,
                4,
                ChangeType.NEW,
                IngestionSource.SCHEDULER,
                null,
                HASH_A,
                createProduct(),
                NOW,
                NOW
        );

        assertNull(change.previousHash());

        assertEquals(
                ChangeType.NEW,
                change.changeType()
        );
    }

    @Test
    void shouldRejectNewChangeWithPreviousHash() {

        assertThrows(
                IllegalArgumentException.class,
                () -> new ProductChange(
                        1,
                        4,
                        ChangeType.NEW,
                        IngestionSource.SCHEDULER,
                        HASH_A,
                        HASH_B,
                        createProduct(),
                        NOW,
                        NOW
                )
        );
    }

    @Test
    void shouldAcceptUpdatedChangeWithDifferentHashes() {

        ProductChange change = new ProductChange(
                1,
                6,
                ChangeType.UPDATED,
                IngestionSource.WEBHOOK,
                HASH_B,
                HASH_A,
                createProduct(),
                NOW,
                NOW
        );

        assertNotEquals(
                change.previousHash(),
                change.currentHash()
        );
    }

    @Test
    void shouldRejectUpdatedChangeWithIdenticalHashes() {

        assertThrows(
                IllegalArgumentException.class,
                () -> new ProductChange(
                        1,
                        6,
                        ChangeType.UPDATED,
                        IngestionSource.EXCEL,
                        HASH_A,
                        HASH_A,
                        createProduct(),
                        NOW,
                        NOW
                )
        );
    }

    private ProductDto createProduct() {

        return new ProductDto(
                1,
                "PHONE001",
                "PARTNER001",
                "iPhone 15",
                "Single",
                true,
                false,
                "White",
                null,
                null,
                true,
                List.of("PCS"),
                List.of()
        );
    }
}