package com.cdms.core.change.detection;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import org.junit.jupiter.api.Test;

import com.cdms.contract.product.ProductDto;
import com.cdms.contract.product.VersionedProductDto;
import com.cdms.core.change.domain.IngestionSource;
import com.cdms.core.change.domain.ProcessingResult;
import com.cdms.core.change.domain.ProductEvent;
import com.cdms.core.change.domain.ProductSnapshot;

class ChangeDetectionEngineTest {

    private static final Instant NOW =
            Instant.parse("2026-12-13T09:21:33Z");

    private static final String HASH_A =
            "a".repeat(64);

    private static final String HASH_B =
            "b".repeat(64);

    private final ChangeDetectionEngine engine =
            new ChangeDetectionEngine();

    @Test
    void shouldDetectNewProduct() {

        assertDecision(
                ProcessingResult.NEW,
                createEvent(1, 4, "White"),
                HASH_A,
                Optional.empty()
        );
    }

    @Test
    void shouldDetectUpdatedProduct() {

        assertDecision(
                ProcessingResult.UPDATED,
                createEvent(1, 5, "Red"),
                HASH_B,
                Optional.of(
                        createSnapshot(1, 4, "White", HASH_A)
                )
        );
    }

    @Test
    void shouldDetectDuplicateProduct() {

        assertDecision(
                ProcessingResult.DUPLICATE,
                createEvent(1, 4, "White"),
                HASH_A,
                Optional.of(
                        createSnapshot(1, 4, "White", HASH_A)
                )
        );
    }

    @Test
    void shouldDetectStaleProductWithDifferentHash() {

        assertDecision(
                ProcessingResult.STALE,
                createEvent(1, 4, "Red"),
                HASH_B,
                Optional.of(
                        createSnapshot(1, 6, "White", HASH_A)
                )
        );
    }

    @Test
    void shouldDetectStaleProductWithSameHash() {

        assertDecision(
                ProcessingResult.STALE,
                createEvent(1, 4, "White"),
                HASH_A,
                Optional.of(
                        createSnapshot(1, 6, "White", HASH_A)
                )
        );
    }

    @Test
    void shouldDetectConflictingProduct() {

        assertDecision(
                ProcessingResult.CONFLICT,
                createEvent(1, 6, "Red"),
                HASH_B,
                Optional.of(
                        createSnapshot(1, 6, "White", HASH_A)
                )
        );
    }

    @Test
    void shouldDetectNoChangeForNewerVersion() {

        assertDecision(
                ProcessingResult.NO_CHANGE,
                createEvent(1, 7, "White"),
                HASH_A,
                Optional.of(
                        createSnapshot(1, 6, "White", HASH_A)
                )
        );
    }

    @Test
    void shouldAcceptNonSequentialVersion() {

        assertDecision(
                ProcessingResult.UPDATED,
                createEvent(1, 10, "Red"),
                HASH_B,
                Optional.of(
                        createSnapshot(1, 4, "White", HASH_A)
                )
        );
    }

    @Test
    void shouldDetectRevertedContentAsUpdate() {

        assertDecision(
                ProcessingResult.UPDATED,
                createEvent(1, 6, "White"),
                HASH_A,
                Optional.of(
                        createSnapshot(1, 5, "Red", HASH_B)
                )
        );
    }

    @Test
    void shouldRejectMismatchedProductIdentity() {

        assertThrows(
                IllegalArgumentException.class,
                () -> engine.detect(
                        createEvent(1, 6, "White"),
                        HASH_A,
                        Optional.of(
                                createSnapshot(
                                        2, 5, "Red", HASH_B
                                )
                        )
                )
        );
    }

    @Test
    void shouldRejectInvalidIncomingHash() {

        assertThrows(
                IllegalArgumentException.class,
                () -> engine.detect(
                        createEvent(1, 6, "White"),
                        "invalid-hash",
                        Optional.empty()
                )
        );
    }

    @Test
    void shouldIgnoreIngestionSourceWhenDetectingDuplicates() {

        ProductSnapshot snapshot =
                createSnapshot(1, 6, "White", HASH_A);

        for (IngestionSource source
                : IngestionSource.values()) {

            ProductEvent event = new ProductEvent(
                    source,
                    new VersionedProductDto(
                            6L,
                            NOW,
                            createProduct(1, "White")
                    ),
                    NOW.plusSeconds(60)
            );

            assertDecision(
                    ProcessingResult.DUPLICATE,
                    event,
                    HASH_A,
                    Optional.of(snapshot)
            );
        }
    }

    private void assertDecision(
            ProcessingResult expected,
            ProductEvent event,
            String hash,
            Optional<ProductSnapshot> snapshot
    ) {

        ChangeDecision decision = engine.detect(
                event,
                hash,
                snapshot
        );

        assertEquals(
                expected,
                decision.result()
        );
    }

    private ProductEvent createEvent(
            int productId,
            long version,
            String color
    ) {

        return new ProductEvent(
                IngestionSource.WEBHOOK,
                new VersionedProductDto(
                        version,
                        NOW,
                        createProduct(productId, color)
                ),
                NOW
        );
    }

    private ProductSnapshot createSnapshot(
            int productId,
            long version,
            String color,
            String hash
    ) {

        return new ProductSnapshot(
                productId,
                version,
                hash,
                createProduct(productId, color),
                NOW,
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