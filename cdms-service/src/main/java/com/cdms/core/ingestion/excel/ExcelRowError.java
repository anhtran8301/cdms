package com.cdms.core.ingestion.excel;

import java.util.Objects;

public record ExcelRowError(

        int rowNumber,

        Integer productId,

        String errorCode,

        String message

) {

    public ExcelRowError {

        if (rowNumber < 2) {

            throw new IllegalArgumentException(
                    "Data row number must be at least 2"
            );
        }

        Objects.requireNonNull(errorCode);
        Objects.requireNonNull(message);
    }
}