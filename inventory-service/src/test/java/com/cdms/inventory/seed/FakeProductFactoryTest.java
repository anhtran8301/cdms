package com.cdms.inventory.seed;

import java.util.HashSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Test;

class FakeProductFactoryTest {

    @Test
    void shouldGenerateSameDataWithSameSeed() {

        var first = new FakeProductFactory(42);
        var second = new FakeProductFactory(42);

        for (int i = 1; i <= 10; i++) {

            assertEquals(
                    first.create("DEMO", i),
                    second.create("DEMO", i)
            );
        }
    }

    @Test
    void shouldGenerateUniqueSkusWithinDataset() {

        var factory = new FakeProductFactory(42);

        var skus = new HashSet<String>();

        for (int i = 1; i <= 1000; i++) {

            var product = factory.create("DEMO", i);

            assertTrue(skus.add(product.sku()));
        }

        assertEquals(1000, skus.size());
    }

    @Test
    void shouldGenerateRequiredFields() {

        var factory = new FakeProductFactory(42);

        var product = factory.create("DEMO", 1);

        assertFalse(product.sku().isBlank());
        assertFalse(product.productName().isBlank());
        assertFalse(product.unitCode().isBlank());
        assertFalse(product.unitName().isBlank());

        assertNotNull(product.categories());
        assertNotNull(product.productUnits());

        assertEquals(
                "FAKE-DEMO-000001",
                product.sku()
        );
    }
}