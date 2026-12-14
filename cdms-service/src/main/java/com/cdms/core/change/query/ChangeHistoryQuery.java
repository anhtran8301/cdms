package com.cdms.core.change.query;

import java.util.Objects;

import com.cdms.core.change.domain.ChangeType;
import com.cdms.core.change.domain.IngestionSource;

public record ChangeHistoryQuery(
        Integer productId,
        ChangeType changeType,
        IngestionSource ingestionSource,
        PageQuery page
) {

    public ChangeHistoryQuery {

        if (productId != null && productId <= 0) {
            throw new IllegalArgumentException(
                    "Product ID must be positive"
            );
        }

        Objects.requireNonNull(page);
    }
}