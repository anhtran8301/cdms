package com.cdms.core.ingestion.excel;

import java.util.Objects;

import com.cdms.contract.product.VersionedProductDto;

public record ExcelParsedRow(

        int rowNumber, // Cần biết chính xác ở dòng nào trong excel

        VersionedProductDto product

) {

    public ExcelParsedRow {

        if (rowNumber < 2) {
            throw new IllegalArgumentException(
                    "Data row number must be at least 2"
            );
        }

        Objects.requireNonNull(product);
    }
}