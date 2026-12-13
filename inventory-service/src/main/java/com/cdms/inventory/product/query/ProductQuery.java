package com.cdms.inventory.product.query;

import java.util.List;

public record ProductQuery(

        String keyword,

        List<String> partnerSkus,

        List<String> skus,

        int pageIndex,

        int pageSize

) {

    public ProductQuery {

        partnerSkus = partnerSkus == null
                ? List.of()
                : List.copyOf(partnerSkus);

        skus = skus == null
                ? List.of()
                : List.copyOf(skus);

        if (pageIndex < 0
                || pageSize <= 0
                || pageSize > 1000) {

            throw new IllegalArgumentException(
                    "Invalid pagination parameters"
            );
        }
    }

    public long offset() {
        return (long) pageIndex * pageSize;
    }
}