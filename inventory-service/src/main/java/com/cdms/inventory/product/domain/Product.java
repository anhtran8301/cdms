package com.cdms.inventory.product.domain;

import java.time.Instant;
import java.util.Objects;

public record Product(

        Integer productId,
        long sourceVersion,
        ProductDetails details,
        Instant createdAt,
        Instant updatedAt

) {

    public Product {
        Objects.requireNonNull(productId);
        Objects.requireNonNull(details);
        Objects.requireNonNull(createdAt);
        Objects.requireNonNull(updatedAt);

        if (productId <= 0) {
            throw new IllegalArgumentException(
                    "Product ID must be positive"
            );
        }

        if (sourceVersion <= 0) {
            throw new IllegalArgumentException(
                    "Source version must be positive"
            );
        }
    }

    public Product update(
            ProductDetails newDetails,
            Instant now
    ) {

        Objects.requireNonNull(newDetails);
        Objects.requireNonNull(now);

        if (details.equals(newDetails)) {
            return this;
        }

        return new Product(
                productId,
                sourceVersion + 1,
                newDetails,
                createdAt,
                now
        );
    }

    public Product activate(Instant now) {
        return update(details.withActive(true), now);
    }

    public Product deactivate(Instant now) {
        return update(details.withActive(false), now);
    }
}