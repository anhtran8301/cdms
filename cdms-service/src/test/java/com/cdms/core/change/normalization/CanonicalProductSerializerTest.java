package com.cdms.core.change.normalization;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Test;

import com.cdms.contract.product.ProductCategoryDto;
import com.cdms.contract.product.ProductDto;
import com.cdms.contract.product.VersionedProductDto;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

class CanonicalProductSerializerTest {

    private final ObjectMapper objectMapper =
            new ObjectMapper().findAndRegisterModules();

    private final CanonicalProductSerializer serializer =
            new CanonicalProductSerializer(
                    new ProductNormalizer()
            );

    @Test
    void shouldSerializePropertiesAlphabetically()
            throws Exception {

        String canonical = serializer.serialize(
                createProduct(
                        "White",
                        List.of("PCS"),
                        List.of()
                )
        );

        JsonNode node =
                objectMapper.readTree(canonical);

        List<String> actualOrder =
                new ArrayList<>();

        node.fieldNames()
                .forEachRemaining(actualOrder::add);

        List<String> expectedOrder =
                new ArrayList<>(actualOrder);

        Collections.sort(expectedOrder);

        assertEquals(expectedOrder, actualOrder);

        assertEquals(13, node.size());
    }

    @Test
    void shouldProduceSameOutputForDifferentArrayOrder() {

        var categoryA =
                new ProductCategoryDto("A", "Accessories");

        var categoryB =
                new ProductCategoryDto("B", "Phones");

        ProductDto first = createProduct(
                "White",
                List.of("PCS", "BOX"),
                List.of(categoryB, categoryA)
        );

        ProductDto second = createProduct(
                "White",
                List.of("BOX", "PCS"),
                List.of(categoryA, categoryB)
        );

        assertEquals(
                serializer.serialize(first),
                serializer.serialize(second)
        );
    }

    @Test
    void shouldDistinguishNullAndEmptyCollections() {

        ProductDto first =
                createProduct("White", null, null);

        ProductDto second =
                createProduct(
                        "White",
                        List.of(),
                        List.of()
                );

        assertNotEquals(
                serializer.serialize(first),
                serializer.serialize(second)
        );
    }

    @Test
    void shouldPreserveCaseSensitivity() {

        ProductDto first =
                createProduct("White", List.of(), List.of());

        ProductDto second =
                createProduct("WHITE", List.of(), List.of());

        assertNotEquals(
                serializer.serialize(first),
                serializer.serialize(second)
        );
    }

    @Test
    void shouldPreserveWhitespace() {

        ProductDto first =
                createProduct("White", List.of(), List.of());

        ProductDto second =
                createProduct(" White ", List.of(), List.of());

        assertNotEquals(
                serializer.serialize(first),
                serializer.serialize(second)
        );
    }

    @Test
    void shouldPreserveNullFields() throws Exception {

        String canonical = serializer.serialize(
                createProduct(
                        null,
                        List.of(),
                        List.of()
                )
        );

        JsonNode node =
                objectMapper.readTree(canonical);

        assertTrue(node.has("color"));
        assertTrue(node.get("color").isNull());

        assertTrue(node.has("description"));
        assertTrue(node.get("description").isNull());
    }

    @Test
    void shouldProduceSameOutputForRevertedProduct()
            throws Exception {

        VersionedProductDto version4 =
                readFixture("product-v4.json");

        VersionedProductDto version6 =
                readFixture("product-v6.json");

        assertNotEquals(
                version4.sourceVersion(),
                version6.sourceVersion()
        );

        assertEquals(
                serializer.serialize(version4.product()),
                serializer.serialize(version6.product())
        );
    }

    @Test
    void shouldProduceDifferentOutputWhenContentChanges()
            throws Exception {

        VersionedProductDto version4 =
                readFixture("product-v4.json");

        VersionedProductDto version5 =
                readFixture("product-v5.json");

        assertNotEquals(
                serializer.serialize(version4.product()),
                serializer.serialize(version5.product())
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