package com.cdms.core.inbox.management;

import java.util.Objects;

import com.cdms.core.change.query.PageQuery;
import com.cdms.core.inbox.domain.InboxStatus;

public record InboxEventQuery(
        InboxStatus status,
        Integer productId,
        PageQuery page
) {

    public InboxEventQuery {

        Objects.requireNonNull(page);

        if (productId != null && productId <= 0) {

            throw new IllegalArgumentException(
                    "Product ID must be positive"
            );
        }
    }
}