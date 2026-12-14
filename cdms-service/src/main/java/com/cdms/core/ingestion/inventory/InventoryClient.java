package com.cdms.core.ingestion.inventory;

import java.util.List;

import com.cdms.contract.product.VersionedProductDto;

public interface InventoryClient {

    List<VersionedProductDto> fetchProducts(
            int pageIndex,
            int pageSize
    );

    VersionedProductDto fetchProduct(
            int productId
    );
}