package com.cdms.core.change.domain;

import java.time.Instant;
import java.util.Objects;

import com.cdms.contract.product.VersionedProductDto;

public record ProductEvent(

        IngestionSource source,
        VersionedProductDto data,
        Instant receivedAt

) {

    public ProductEvent {

        Objects.requireNonNull(source);
        Objects.requireNonNull(data);
        Objects.requireNonNull(receivedAt);
        Objects.requireNonNull(data.product());
        Objects.requireNonNull(data.product().productId());

        if (data.product().productId() <= 0) {
            throw new IllegalArgumentException(
                    "Product ID must be positive"
            );
        }

        if (data.sourceVersion() == null
                || data.sourceVersion() <= 0) {

            throw new IllegalArgumentException(
                    "Source version must be positive"
            );
        }

        Objects.requireNonNull(data.sourceUpdatedAt());
    }

    public int productId() {
        return data.product().productId();
    }

    public long sourceVersion() {
        return data.sourceVersion();
    }
}