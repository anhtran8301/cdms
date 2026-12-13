package com.cdms.inventory.product.dto;

import java.util.List;

public record CreateProductResponseDto(

        Integer productId,

        String sku,

        String partnerSKU,

        List<Object> barcodes,

        List<Object> errors,

        boolean status

) {
}