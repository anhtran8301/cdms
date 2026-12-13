package com.cdms.inventory.seed;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import org.springframework.stereotype.Service;

import com.cdms.inventory.product.dto.CreateProductRequest;
import com.cdms.inventory.product.service.ProductService;

@Service
public class ProductSeedService {

    private static final int BATCH_SIZE = 500;

    private final ProductService productService;

    public ProductSeedService(
            ProductService productService
    ) {
        this.productService = productService;
    }

    public ProductSeedResult generate(
            ProductSeedRequest request
    ) {

        long startedAt = System.nanoTime();

        FakeProductFactory factory =
                new FakeProductFactory(request.seed());

        int created = 0;

        List<CreateProductRequest> batch =
                new ArrayList<>(BATCH_SIZE);

        for (int i = 1; i <= request.count(); i++) {

            batch.add(
                    factory.create(
                            request.dataset(),
                            i
                    )
            );

            if (batch.size() == BATCH_SIZE
                    || i == request.count()) {

                created += productService
                        .createProducts(List.copyOf(batch))
                        .size();

                batch.clear();
            }
        }

        long durationMs = TimeUnit.NANOSECONDS.toMillis(
                System.nanoTime() - startedAt
        );

        return new ProductSeedResult(
                request.dataset(),
                request.seed(),
                request.count(),
                created,
                durationMs
        );
    }
}