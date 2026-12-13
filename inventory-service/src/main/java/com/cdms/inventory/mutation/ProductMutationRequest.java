package com.cdms.inventory.mutation;

import jakarta.validation.constraints.Size;

public record ProductMutationRequest(

        @Size(min = 1, max = 255)
        String color,

        @Size(min = 1, max = 255)
        String productName,

        Boolean isActive

) {
}