package com.cdms.core.change.query;

public class ProductSnapshotNotFoundException
        extends RuntimeException {

    public ProductSnapshotNotFoundException(
            int productId
    ) {

        super(
                "Product snapshot not found: "
                        + productId
        );
    }
}