package com.cdms.core.change.domain;

import java.time.Instant;
import java.util.Objects;

import com.cdms.contract.product.ProductDto;

public record ProductChange(

        int productId,

        long sourceVersion,

        ChangeType changeType,

        IngestionSource ingestionSource,

        String previousHash,

        String currentHash,

        ProductDto product,

        Instant sourceUpdatedAt,

        Instant processedAt

) {

    public ProductChange {

        Objects.requireNonNull(changeType);
        Objects.requireNonNull(ingestionSource);
        Objects.requireNonNull(currentHash);
        Objects.requireNonNull(product);
        Objects.requireNonNull(sourceUpdatedAt);
        Objects.requireNonNull(processedAt);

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

        if (!currentHash.matches("[0-9a-f]{64}")) {

            throw new IllegalArgumentException(
                    "Invalid current content hash"
            );
        }

        if (changeType == ChangeType.NEW
                && previousHash != null) {

            throw new IllegalArgumentException(
                    "New product cannot have a previous hash"
            );
        }

        if (changeType == ChangeType.UPDATED) {

            if (previousHash == null
                    || !previousHash.matches("[0-9a-f]{64}")) {

                throw new IllegalArgumentException(
                        "Invalid previous content hash"
                );
            }

            if (previousHash.equals(currentHash)) {

                throw new IllegalArgumentException(
                        "Updated product must have different hashes"
                );
            }
        }
    }
}