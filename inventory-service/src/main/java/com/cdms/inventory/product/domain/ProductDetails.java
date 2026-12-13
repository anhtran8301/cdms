package com.cdms.inventory.product.domain;

import com.cdms.contract.product.ProductCategoryDto;

import java.util.List;
import java.util.Objects;

public record ProductDetails(

        String sku,
        String partnerSKU,
        String productName,
        String assetType,
        boolean hasSerial,
        boolean hasExpiration,
        String color,
        String size,
        String description,
        boolean isActive,
        List<String> units,
        List<ProductCategoryDto> categories

) {

    public ProductDetails {
        Objects.requireNonNull(sku, "SKU is required");
        Objects.requireNonNull(productName, "Product name is required");

        units = units == null
                ? List.of()
                : List.copyOf(units);

        categories = categories == null
                ? List.of()
                : List.copyOf(categories);
    }

    public ProductDetails withActive(boolean active) {

        return new ProductDetails(
                sku,
                partnerSKU,
                productName,
                assetType,
                hasSerial,
                hasExpiration,
                color,
                size,
                description,
                active,
                units,
                categories
        );
    }
}