package com.cdms.inventory.product.domain;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Test;

class ProductTest {

    private static final Instant CREATED_AT =
            Instant.parse("2026-12-12T10:00:00Z");

    private static final Instant UPDATED_AT =
            Instant.parse("2026-12-12T11:00:00Z");

    @Test
    void shouldIncreaseVersionWhenContentChanges() {

        Product product = createProduct();

        Product updated = product.update(
                createDetails("White"),
                UPDATED_AT
        );

        assertEquals(2, updated.sourceVersion());
        assertEquals("White", updated.details().color());
        assertEquals(UPDATED_AT, updated.updatedAt());
    }

    @Test
    void shouldPreserveVersionWhenContentIsUnchanged() {

        Product product = createProduct();

        Product updated = product.update(
                createDetails("Black"),
                UPDATED_AT
        );

        assertSame(product, updated);
        assertEquals(1, updated.sourceVersion());
        assertEquals(CREATED_AT, updated.updatedAt());
    }

    @Test
    void shouldPreserveOriginalProductAfterUpdate() {

        Product product = createProduct();

        product.update(
                createDetails("White"),
                UPDATED_AT
        );

        assertEquals(1, product.sourceVersion());
        assertEquals("Black", product.details().color());
    }

    @Test
    void shouldPreserveIdentityAndCreatedAt() {

        Product product = createProduct();

        Product updated = product.update(
                createDetails("White"),
                UPDATED_AT
        );

        assertEquals(
                product.productId(),
                updated.productId()
        );

        assertEquals(
                product.createdAt(),
                updated.createdAt()
        );
    }

    @Test
    void shouldIncreaseVersionWhenDeactivated() {

        Product product = createProduct();

        Product updated =
                product.deactivate(UPDATED_AT);

        assertFalse(updated.details().isActive());
        assertEquals(2, updated.sourceVersion());
    }

    @Test
    void shouldNotIncreaseVersionWhenAlreadyActive() {

        Product product = createProduct();

        Product updated =
                product.activate(UPDATED_AT);

        assertSame(product, updated);
        assertEquals(1, updated.sourceVersion());
    }

    @Test
    void shouldIncreaseVersionWhenReactivated() {

        Product product = createProduct();

        Product inactive =
                product.deactivate(UPDATED_AT);

        Product active =
                inactive.activate(
                        UPDATED_AT.plusSeconds(60)
                );

        assertTrue(active.details().isActive());
        assertEquals(3, active.sourceVersion());
    }

    @Test
    void shouldRejectInvalidVersion() {

        assertThrows(
                IllegalArgumentException.class,
                () -> new Product(
                        1001,
                        0,
                        createDetails("Black"),
                        CREATED_AT,
                        CREATED_AT
                )
        );
    }

    private Product createProduct() {

        return new Product(
                1001,
                1,
                createDetails("Black"),
                CREATED_AT,
                CREATED_AT
        );
    }

    private ProductDetails createDetails(String color) {

        return new ProductDetails(
                "PHONE001",
                "PARTNER001",
                "iPhone 15",
                "Single",
                true,
                false,
                color,
                null,
                "Apple smartphone",
                true,
                List.of("PCS"),
                List.of()
        );
    }
}