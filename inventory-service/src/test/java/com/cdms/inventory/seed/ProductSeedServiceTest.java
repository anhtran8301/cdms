package com.cdms.inventory.seed;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import org.junit.jupiter.api.Test;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.cdms.inventory.product.service.ProductService;

class ProductSeedServiceTest {

    @Test
    void shouldSplitProductsIntoBatches() {

        ProductService productService =
                mock(ProductService.class);

        List<Integer> batchSizes = new ArrayList<>();

        when(productService.createProducts(anyList()))
                .thenAnswer(invocation -> {

                    List<?> requests =
                            invocation.getArgument(0);

                    batchSizes.add(requests.size());

                    return Collections.nCopies(
                            requests.size(),
                            null
                    );
                });

        ProductSeedService service =
                new ProductSeedService(productService);

        ProductSeedResult result = service.generate(
                new ProductSeedRequest(
                        "DEMO",
                        1200,
                        42L
                )
        );

        assertEquals(1200, result.created());
        assertEquals(1200, result.requested());

        assertEquals(
                List.of(500, 500, 200),
                batchSizes
        );

        verify(productService, times(3))
                .createProducts(anyList());

        verifyNoMoreInteractions(productService);
    }
}