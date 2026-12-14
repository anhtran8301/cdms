package com.cdms.core.ingestion.excel;

public enum ExcelProductColumn {

    PRODUCT_ID("productId", true),
    SOURCE_VERSION("sourceVersion", true),
    SOURCE_UPDATED_AT("sourceUpdatedAt", true),

    SKU("sku", false),
    PARTNER_SKU("partnerSKU", false),
    PRODUCT_NAME("productName", false),
    ASSET_TYPE("assetType", false),

    HAS_SERIAL("hasSerial", true),
    HAS_EXPIRATION("hasExpiration", true),

    COLOR("color", false),
    SIZE("size", false),
    DESCRIPTION("description", false),

    IS_ACTIVE("isActive", true),

    UNITS("units", false),
    CATEGORIES("categories", false);

    private final String header;

    private final boolean required;

    ExcelProductColumn(
            String header,
            boolean required
    ) {
        this.header = header;
        this.required = required;
    }

    public String header() {
        return header;
    }

    public boolean required() {
        return required;
    }
}