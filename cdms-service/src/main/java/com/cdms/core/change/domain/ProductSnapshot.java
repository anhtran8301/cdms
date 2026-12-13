package com.cdms.core.change.domain;

import java.time.Instant;
import java.util.Objects;

import com.cdms.contract.product.ProductDto;

public record ProductSnapshot(

        int productId,

        long sourceVersion,

        String contentHash,

        ProductDto product,

        Instant sourceUpdatedAt,

        Instant createdAt,

        Instant lastProcessedAt

) {

    public ProductSnapshot {

        Objects.requireNonNull(contentHash);
        Objects.requireNonNull(product);
        Objects.requireNonNull(sourceUpdatedAt);
        Objects.requireNonNull(createdAt);
        Objects.requireNonNull(lastProcessedAt);

        if (productId <= 0 || sourceVersion <= 0) {

            throw new IllegalArgumentException(
                    "Invalid product identity or version"
            );
        }

        if (!Objects.equals(
                product.productId(), productId)) {

            throw new IllegalArgumentException(
                    "Product identity mismatch"
            );
        }

        if (!contentHash.matches("[0-9a-f]{64}")) {

            throw new IllegalArgumentException(
                    "Invalid SHA-256 content hash"
            );
        }
    }
}