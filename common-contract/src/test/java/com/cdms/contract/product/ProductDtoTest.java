package com.cdms.contract.product;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ProductDtoTest {

    @Test
    void shouldProtectProductFromExternalListModification() {

        List<String> units = new ArrayList<>();
        units.add("PCS");

        ProductDto product = createProduct(units);

        units.add("BOX");

        assertEquals(
                List.of("PCS"),
                product.units()
        );
    }

    @Test
    void shouldPreventModificationThroughAccessor() {

        ProductDto product = createProduct(
                List.of("PCS")
        );

        assertThrows(
                UnsupportedOperationException.class,
                () -> product.units().add("BOX")
        );
    }

    @Test
    void shouldPreserveNullUnits() {

        ProductDto product = createProduct(null);

        assertNull(product.units());
    }

    private ProductDto createProduct(List<String> units) {

        return new ProductDto(
                1001,
                "PHONE001",
                "PARTNER001",
                "iPhone 15",
                "Single",
                true,
                false,
                "Black",
                null,
                "Apple smartphone",
                true,
                units,
                List.of()
        );
    }
}