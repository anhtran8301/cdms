package com.cdms.inventory.product.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record ProductUnitRequest(

        String unitCode,

        String unitName,

        @NotNull
        @Positive
        Integer baseUnitQty,

        @NotNull
        Boolean isBaseUnit

) {
}