package com.cdms.contract.product;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.time.Instant;

public record VersionedProductDto(

        @NotNull
        @Positive
        Long sourceVersion,

        @NotNull
        Instant sourceUpdatedAt,

        @NotNull
        @Valid
        ProductDto product

) {
}