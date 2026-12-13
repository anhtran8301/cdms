package com.cdms.inventory.product.domain;

import java.util.List;
import java.util.Objects;

import com.cdms.contract.product.ProductCategoryDto;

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

    public ProductDetails withChanges(
        String newColor,
        String newProductName,
        Boolean newActive
        ) {

        return new ProductDetails(
                sku,
                partnerSKU,

                newProductName == null
                        ? productName
                        : newProductName,

                assetType,
                hasSerial,
                hasExpiration,

                newColor == null
                        ? color
                        : newColor,

                size,
                description,

                newActive == null
                        ? isActive
                        : newActive,

                units,
                categories
        );
        }
}