package com.cdms.inventory.seed;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

public record ProductSeedRequest(

        @NotBlank
        @Pattern(regexp = "[A-Za-z0-9_-]{1,30}")
        String dataset,

        @NotNull
        @Min(1)
        @Max(10000)
        Integer count,

        @NotNull
        Long seed

) {
}