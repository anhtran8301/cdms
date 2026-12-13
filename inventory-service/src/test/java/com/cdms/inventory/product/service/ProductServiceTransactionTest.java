package com.cdms.inventory.product.service;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.dao.DataAccessException;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.cdms.inventory.product.dto.CreateProductRequest;
import com.cdms.inventory.product.repository.ProductRepository;

@Testcontainers
@SpringBootTest
class ProductServiceTransactionTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres =
            new PostgreSQLContainer<>("postgres:17");

    @Autowired
    private ProductService service;

    @Autowired
    private ProductRepository repository;

    @Test
    void shouldRollbackEntireBatchWhenOneProductFails() {

        long before = repository.count();

        var valid = createRequest("VALID-SKU");

        var invalid = createRequest("X".repeat(256));

        assertThrows(
                DataAccessException.class,
                () -> service.createProducts(
                        List.of(valid, invalid)
                )
        );

        long after = repository.count();

        assertEquals(before, after);

        assertTrue(
                repository.findByPartnerSku(
                        "PARTNER-VALID-SKU"
                ).isEmpty()
        );
    }

    private CreateProductRequest createRequest(String sku) {

        return new CreateProductRequest(
                sku,
                "PARTNER-" + sku,
                "Test Product",
                "Single",
                1,
                false,
                "Black",
                null,
                null,
                "PCS",
                "Piece",
                List.of(),
                List.of()
        );
    }
}