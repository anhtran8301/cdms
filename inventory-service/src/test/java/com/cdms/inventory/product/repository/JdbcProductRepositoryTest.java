package com.cdms.inventory.product.repository;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.cdms.inventory.product.domain.Product;
import com.cdms.inventory.product.domain.ProductDetails;
import com.cdms.inventory.product.query.ProductQuery;

@Testcontainers
@SpringBootTest
@Transactional
class JdbcProductRepositoryTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres =
            new PostgreSQLContainer<>("postgres:17");

    @Autowired
    private ProductRepository repository;

    private static final Instant NOW =
            Instant.parse("2026-12-13T10:00:00Z");

    @Test
    void shouldInsertProduct() {

        Product product = repository.insert(
                createDetails("PHONE001", "Black"),
                NOW
        );

        assertNotNull(product.productId());
        assertTrue(product.productId() > 0);
        assertEquals(1, product.sourceVersion());
        assertEquals(NOW, product.createdAt());
        assertEquals(NOW, product.updatedAt());
        assertEquals("Black", product.details().color());
    }

    @Test
    void shouldFindProductById() {

        Product inserted = repository.insert(
                createDetails("PHONE001", "Black"),
                NOW
        );

        Product found = repository
                .findById(inserted.productId())
                .orElseThrow();

        assertEquals(inserted, found);
    }

    @Test
    void shouldReturnEmptyWhenProductDoesNotExist() {

        assertTrue(
                repository.findById(Integer.MAX_VALUE)
                        .isEmpty()
        );
    }

    @Test
    void shouldFindProductByPartnerSku() {

        Product inserted = repository.insert(
                createDetails("PHONE001", "Black"),
                NOW
        );

        Product found = repository
                .findByPartnerSku("PARTNER-PHONE001")
                .orElseThrow();

        assertEquals(
                inserted.productId(),
                found.productId()
        );
    }

    @Test
    void shouldUpdateProductAndVersion() {

        Product inserted = repository.insert(
                createDetails("PHONE001", "Black"),
                NOW
        );

        Product locked = repository
                .findByIdForUpdate(inserted.productId())
                .orElseThrow();

        Product updated = locked.update(
                createDetails("PHONE001", "White"),
                NOW.plusSeconds(60)
        );

        Product saved = repository.update(updated);

        assertEquals(2, saved.sourceVersion());
        assertEquals("White", saved.details().color());
        assertEquals(NOW, saved.createdAt());

        assertEquals(
                NOW.plusSeconds(60),
                saved.updatedAt()
        );
    }

    @Test
    void shouldSupportPagination() {

        for (int i = 1; i <= 5; i++) {
            repository.insert(
                    createDetails("PHONE00" + i, "Black"),
                    NOW
            );
        }

        List<Product> firstPage =
                repository.findAll(0, 2);

        List<Product> secondPage =
                repository.findAll(1, 2);

        List<Product> thirdPage =
                repository.findAll(2, 2);

        assertEquals(2, firstPage.size());
        assertEquals(2, secondPage.size());
        assertEquals(1, thirdPage.size());

        assertTrue(
                firstPage.getLast().productId()
                        < secondPage.getFirst().productId()
        );

        assertEquals(5, repository.count());
    }

    @Test
    void shouldPreserveJsonPayload() {

        ProductDetails details =
                createDetails("PHONE001", "Black");

        Product inserted =
                repository.insert(details, NOW);

        Product found = repository
                .findById(inserted.productId())
                .orElseThrow();

        assertEquals(details, found.details());
    }

    @Test
    void shouldRejectInvalidPagination() {

        assertThrows(
                IllegalArgumentException.class,
                () -> repository.findAll(-1, 10)
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> repository.findAll(0, 0)
        );
    }

    private ProductDetails createDetails(
            String sku,
            String color
    ) {

        return new ProductDetails(
                sku,
                "PARTNER-" + sku,
                "Test Product",
                "Single",
                true,
                false,
                color,
                null,
                "Integration test product",
                true,
                List.of("PCS", "BOX"),
                List.of()
        );
    }

    @Test
        void shouldFilterProductsBySku() {

        repository.insert(
                createDetails("PHONE001", "Black"), NOW
        );

        repository.insert(
                createDetails("PHONE002", "White"), NOW
        );

        var result = repository.search(
                new ProductQuery(
                        null,
                        List.of(),
                        List.of("PHONE002"),
                        0,
                        10
                )
        );

        assertEquals(1, result.size());
        assertEquals(
                "PHONE002",
                result.getFirst().details().sku()
        );
        }

        @Test
        void shouldFilterProductsByPartnerSku() {

        repository.insert(
                createDetails("PHONE001", "Black"), NOW
        );

        repository.insert(
                createDetails("PHONE002", "White"), NOW
        );

        var result = repository.search(
                new ProductQuery(
                        null,
                        List.of("PARTNER-PHONE001"),
                        List.of(),
                        0,
                        10
                )
        );

        assertEquals(1, result.size());

        assertEquals(
                "PARTNER-PHONE001",
                result.getFirst().details().partnerSKU()
        );
        }

        @Test
        void shouldFilterKeywordIgnoringCase() {

        repository.insert(
                createDetails("PHONE001", "Black"), NOW
        );

        repository.insert(
                createDetails("LAPTOP001", "White"), NOW
        );

        var result = repository.search(
                new ProductQuery(
                        "phone",
                        List.of(),
                        List.of(),
                        0,
                        10
                )
        );

        assertEquals(1, result.size());
        assertEquals(
                "PHONE001",
                result.getFirst().details().sku()
        );
        }

        @Test
        void shouldApplyPaginationAfterFiltering() {

        repository.insert(
                createDetails("LAPTOP001", "Black"), NOW
        );

        repository.insert(
                createDetails("PHONE001", "Black"), NOW
        );

        repository.insert(
                createDetails("PHONE002", "White"), NOW
        );

        var result = repository.search(
                new ProductQuery(
                        "phone",
                        List.of(),
                        List.of(),
                        1,
                        1
                )
        );

        assertEquals(1, result.size());
        assertEquals(
                "PHONE002",
                result.getFirst().details().sku()
        );
        }

        @Test
        void shouldCombineMultipleFiltersUsingAnd() {

        repository.insert(
                createDetails("PHONE001", "Black"), NOW
        );

        repository.insert(
                createDetails("PHONE002", "White"), NOW
        );

        repository.insert(
                createDetails("LAPTOP001", "Black"), NOW
        );

        var result = repository.search(
                new ProductQuery(
                        "phone",
                        List.of("PARTNER-PHONE002"),
                        List.of("PHONE001", "PHONE002"),
                        0,
                        10
                )
        );

        assertEquals(1, result.size());

        assertEquals(
                "PHONE002",
                result.getFirst().details().sku()
        );
        }
}