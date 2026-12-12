package com.cdms.contract.product;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public record ProductDto(

        @NotNull
        @Positive
        Integer productId,

        String sku,

        String partnerSKU,

        String productName,

        String assetType,

        @NotNull
        Boolean hasSerial,

        @NotNull
        Boolean hasExpiration,

        String color,

        String size,

        String description,

        @NotNull
        Boolean isActive,

        List<String> units,

        @Valid
        List<ProductCategoryDto> categories

) {

    public ProductDto {
        units = immutableCopy(units);
        categories = immutableCopy(categories);
    }

    private static <T> List<T> immutableCopy(List<T> values) {
        return values == null
                ? null
                : Collections.unmodifiableList(
                        new ArrayList<>(values)
                );
    }
}