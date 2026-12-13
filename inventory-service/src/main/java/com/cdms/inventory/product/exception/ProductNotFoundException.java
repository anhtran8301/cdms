package com.cdms.inventory.product.exception;

public class ProductNotFoundException
        extends RuntimeException {

    public ProductNotFoundException(int productId) {
        super("Product not found: " + productId);
    }

    public ProductNotFoundException(String partnerSku) {
        super("Product not found with partner SKU: "
                + partnerSku);
    }
}