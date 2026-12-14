package com.cdms.core.change.hashing;

import java.io.InputStream;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Test;

import com.cdms.contract.product.ProductCategoryDto;
import com.cdms.contract.product.ProductDto;
import com.cdms.contract.product.VersionedProductDto;
import com.cdms.core.change.normalization.CanonicalProductSerializer;
import com.cdms.core.change.normalization.ProductNormalizer;
import com.fasterxml.jackson.databind.ObjectMapper;

class ProductContentHasherTest {

    private final ObjectMapper objectMapper =
            new ObjectMapper().findAndRegisterModules();

    private final ProductContentHasher hasher =
            new ProductContentHasher(
                    new CanonicalProductSerializer(
                            new ProductNormalizer()
                    ),
                    new Sha256Hasher()
            );

    @Test
    void shouldProduceSameHashForRevertedProduct()
            throws Exception {

        var version4 = readFixture("product-v4.json");

        var version6 = readFixture("product-v6.json");

        assertEquals(
                hasher.hash(version4.product()),
                hasher.hash(version6.product())
        );
    }

    @Test
    void shouldProduceDifferentHashWhenProductChanges()
            throws Exception {

        var version4 = readFixture("product-v4.json");

        var version5 = readFixture("product-v5.json");

        assertNotEquals(
                hasher.hash(version4.product()),
                hasher.hash(version5.product())
        );
    }

    @Test
    void shouldProduceSameHashForDifferentUnitOrder() {

        ProductDto first = createProduct(
                "White",
                List.of("PCS", "BOX"),
                List.of()
        );

        ProductDto second = createProduct(
                "White",
                List.of("BOX", "PCS"),
                List.of()
        );

        assertEquals(
                hasher.hash(first),
                hasher.hash(second)
        );
    }

    @Test
    void shouldProduceSameHashForDifferentCategoryOrder() {

        var categoryA =
                new ProductCategoryDto("A", "Accessories");

        var categoryB =
                new ProductCategoryDto("B", "Phones");

        ProductDto first = createProduct(
                "White",
                List.of("PCS"),
                List.of(categoryA, categoryB)
        );

        ProductDto second = createProduct(
                "White",
                List.of("PCS"),
                List.of(categoryB, categoryA)
        );

        assertEquals(
                hasher.hash(first),
                hasher.hash(second)
        );
    }

    @Test
    void shouldDistinguishNullAndEmptyCollections() {

        ProductDto first = createProduct(
                "White",
                null,
                null
        );

        ProductDto second = createProduct(
                "White",
                List.of(),
                List.of()
        );

        assertNotEquals(
                hasher.hash(first),
                hasher.hash(second)
        );
    }

    @Test
    void shouldGenerateDatabaseCompatibleHash()
            throws Exception {

        var fixture = readFixture("product-v6.json");

        String result =
                hasher.hash(fixture.product());

        assertEquals(64, result.length());

        assertTrue(
                result.matches("[0-9a-f]{64}")
        );
    }

    private VersionedProductDto readFixture(
            String filename
    ) throws Exception {

        String path =
                "/fixtures/products/" + filename;

        try (InputStream input =
                     getClass().getResourceAsStream(path)) {

            assertNotNull(input, "Missing fixture: " + path);

            return objectMapper.readValue(
                    input,
                    VersionedProductDto.class
            );
        }
    }

    private ProductDto createProduct(
            String color,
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
                color,
                null,
                null,
                true,
                units,
                categories
        );
    }
}