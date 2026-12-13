package com.cdms.inventory.product.service;

import java.time.Instant;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.cdms.inventory.product.domain.Product;
import com.cdms.inventory.product.domain.ProductDetails;
import com.cdms.inventory.product.dto.UpdateProductRequest;
import com.cdms.inventory.product.repository.ProductRepository;

@Testcontainers
@SpringBootTest
class ProductServiceConcurrencyTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres =
            new PostgreSQLContainer<>("postgres:17");

    @Autowired
    private ProductService service;

    @Autowired
    private ProductRepository repository;

    @Test
    void shouldPreserveVersionDuringConcurrentUpdates()
            throws Exception {

        Product initial = repository.insert(
                createDetails(),
                Instant.now()
        );

        int productId = initial.productId();

        int workers = 10;

        ExecutorService executor =
                Executors.newFixedThreadPool(workers);

        CountDownLatch ready =
                new CountDownLatch(workers);

        CountDownLatch start =
                new CountDownLatch(1);

        try {

            var futures = new java.util.ArrayList<
                    java.util.concurrent.Future<?>
                    >();

            for (int i = 0; i < workers; i++) {

                String color = "Color-" + i;

                futures.add(executor.submit(() -> {

                    ready.countDown();

                    if (!start.await(10, TimeUnit.SECONDS)) {
                        throw new IllegalStateException(
                                "Start signal timeout"
                        );
                    }

                    service.updateProduct(
                            productId,
                            createUpdateRequest(color)
                    );

                    return null;
                }));
            }

            assertTrue(
                    ready.await(10, TimeUnit.SECONDS)
            );

            start.countDown();

            for (var future : futures) {
                future.get(30, TimeUnit.SECONDS);
            }

            Product result = repository.findById(productId)
                    .orElseThrow();

            assertEquals(
                    1L + workers,
                    result.sourceVersion()
            );

            assertTrue(
                    result.details().color()
                            .startsWith("Color-")
            );

        } finally {

            start.countDown();
            executor.shutdownNow();
            executor.awaitTermination(
                    10,
                    TimeUnit.SECONDS
            );
        }
    }

    private ProductDetails createDetails() {

        return new ProductDetails(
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
                List.of("PCS"),
                List.of()
        );
    }

    private UpdateProductRequest createUpdateRequest(
            String color
    ) {

        return new UpdateProductRequest(
                "PHONE001",
                "PARTNER001",
                "iPhone 15",
                "Single",
                1,
                false,
                color,
                null,
                "Apple smartphone",
                "PCS",
                "Piece",
                List.of(),
                List.of()
        );
    }
}