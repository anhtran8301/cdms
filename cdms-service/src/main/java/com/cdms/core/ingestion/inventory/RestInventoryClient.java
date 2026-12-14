package com.cdms.core.ingestion.inventory;

import java.util.List;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import com.cdms.contract.product.VersionedProductDto;

@Component
public class RestInventoryClient
        implements InventoryClient {

    private static final String VERSIONED_PRODUCTS_PATH =
            "/internal/products/versioned";

    private static final int MAX_PAGE_SIZE = 1000;

    private static final ParameterizedTypeReference<
            List<VersionedProductDto>> PRODUCT_LIST_TYPE =
            new ParameterizedTypeReference<>() {};

    private final RestClient restClient;

    public RestInventoryClient(
            @Qualifier("inventoryRestClient")
            RestClient restClient
    ) {
        this.restClient = restClient;
    }

    @Override
    public List<VersionedProductDto> fetchProducts(
            int pageIndex,
            int pageSize
    ) {

        validatePagination(pageIndex, pageSize);

        try {

            List<VersionedProductDto> products =
                    restClient.get()
                            .uri(uriBuilder -> uriBuilder
                                    .path(VERSIONED_PRODUCTS_PATH)
                                    .queryParam(
                                            "PageIndex",
                                            pageIndex
                                    )
                                    .queryParam(
                                            "PageSize",
                                            pageSize
                                    )
                                    .build()
                            )
                            .retrieve()
                            .body(PRODUCT_LIST_TYPE);

            if (products == null) {

                throw new InventoryClientException(
                        "Inventory returned an empty response body"
                );
            }

            if (products.stream().anyMatch(
                    java.util.Objects::isNull)) {

                throw new InventoryClientException(
                        "Inventory returned a null product"
                );
            }

            return List.copyOf(products);

        } catch (RestClientException exception) {

            throw new InventoryClientException(
                    "Failed to fetch inventory products: page="
                            + pageIndex
                            + ", size="
                            + pageSize,
                    exception
            );
        }
    }

    @Override
    public VersionedProductDto fetchProduct(
            int productId
    ) {

        if (productId <= 0) {

            throw new IllegalArgumentException(
                    "Product ID must be positive"
            );
        }

        try {

            VersionedProductDto product =
                    restClient.get()
                            .uri(
                                    VERSIONED_PRODUCTS_PATH
                                            + "/{id}",
                                    productId
                            )
                            .retrieve()
                            .body(
                                    VersionedProductDto.class
                            );

            if (product == null) {

                throw new InventoryClientException(
                        "Inventory returned an empty response body"
                );
            }

            return product;

        } catch (RestClientException exception) {

            throw new InventoryClientException(
                    "Failed to fetch inventory product: "
                            + productId,
                    exception
            );
        }
    }

    private void validatePagination(
            int pageIndex,
            int pageSize
    ) {

        if (pageIndex < 0) {

            throw new IllegalArgumentException(
                    "Page index must not be negative"
            );
        }

        if (pageSize <= 0
                || pageSize > MAX_PAGE_SIZE) {

            throw new IllegalArgumentException(
                    "Page size must be between 1 and "
                            + MAX_PAGE_SIZE
            );
        }
    }
}