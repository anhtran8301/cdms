package com.cdms.inventory.product.dto;

import com.cdms.contract.product.ProductCategoryDto;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.util.List;

public record CreateProductRequest(

        @NotBlank
        String sku,

        String partnerSKU,

        @NotBlank
        String productName,

        String assetType,

        @Min(1)
        @Max(2)
        Integer serialType,

        Boolean isExpiryDate,

        String color,

        String size,

        String description,

        @NotBlank
        String unitCode,

        @NotBlank
        String unitName,

        @NotNull
        List<@NotNull @Valid ProductUnitRequest> productUnits,

        @NotNull
        List<@NotNull @Valid ProductCategoryDto> categories

) {
}