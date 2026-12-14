package com.cdms.core.ingestion.excel;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.unit.DataSize;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

@Validated
@ConfigurationProperties(prefix = "cdms.excel")
public record ExcelUploadProperties(

        @NotNull
        DataSize maxFileSize,

        @Min(1)
        int maxRows,

        @NotBlank
        String sheetName

) {

    public ExcelUploadProperties {

        if (maxFileSize == null
                || maxFileSize.toBytes() <= 0) {

            throw new IllegalArgumentException(
                    "Maximum file size must be positive"
            );
        }
    }
}