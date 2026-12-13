package com.cdms.core.change.normalization;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Test;

import com.cdms.contract.product.ProductCategoryDto;
import com.cdms.contract.product.ProductDto;

class ProductNormalizerTest {

    private final ProductNormalizer normalizer =
            new ProductNormalizer();

    @Test
    void shouldNormalizeUnitOrder() {

        ProductDto product = createProduct(
                List.of("PCS", "BOX", "BAG"),
                List.of()
        );

        ProductDto result =
                normalizer.normalize(product);

        assertEquals(
                List.of("BAG", "BOX", "PCS"),
                result.units()
        );
    }

    @Test
    void shouldNormalizeCategoryOrder() {

        var categoryA =
                new ProductCategoryDto("A", "Accessories");

        var categoryB =
                new ProductCategoryDto("A", "Electronics");

        var categoryC =
                new ProductCategoryDto("B", "Phones");

        ProductDto product = createProduct(
                List.of("PCS"),
                List.of(categoryC, categoryB, categoryA)
        );

        ProductDto result =
                normalizer.normalize(product);

        assertEquals(
                List.of(categoryA, categoryB, categoryC),
                result.categories()
        );
    }

    @Test
    void shouldPreserveNullCollections() {

        ProductDto product =
                createProduct(null, null);

        ProductDto result =
                normalizer.normalize(product);

        assertNull(result.units());
        assertNull(result.categories());
    }

    @Test
    void shouldPreserveEmptyCollections() {

        ProductDto product =
                createProduct(List.of(), List.of());

        ProductDto result =
                normalizer.normalize(product);

        assertTrue(result.units().isEmpty());
        assertTrue(result.categories().isEmpty());
    }

    @Test
    void shouldPreserveDuplicateAndNullElements() {

        ProductDto product = createProduct(
                Arrays.asList("PCS", null, "BOX", "PCS"),
                List.of()
        );

        ProductDto result =
                normalizer.normalize(product);

        assertEquals(
                Arrays.asList(null, "BOX", "PCS", "PCS"),
                result.units()
        );
    }

    @Test
    void shouldNotModifyOriginalPayload() {

        ProductDto original = createProduct(
                List.of("PCS", "BOX"),
                List.of()
        );

        normalizer.normalize(original);

        assertEquals(
                List.of("PCS", "BOX"),
                original.units()
        );
    }

    private ProductDto createProduct(
            List<String> units,
            List<ProductCategoryDto> categories
    ) {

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
                units,
                categories
        );
    }
}