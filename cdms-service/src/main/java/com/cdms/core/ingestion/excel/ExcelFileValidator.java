package com.cdms.core.ingestion.excel;

import java.util.Locale;

import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

@Component
public class ExcelFileValidator {

    private final ExcelUploadProperties properties;

    public ExcelFileValidator(
            ExcelUploadProperties properties
    ) {
        this.properties = properties;
    }

    public void validate(MultipartFile file) {

        if (file == null || file.isEmpty()) {

            throw new ExcelValidationException(
                    "Excel file must not be empty"
            );
        }

        String filename = file.getOriginalFilename();

        if (filename == null
                || filename.isBlank()
                || !filename.toLowerCase(Locale.ROOT)
                        .endsWith(".xlsx")) {

            throw new ExcelValidationException(
                    "Only .xlsx files are supported"
            );
        }

        if (file.getSize()
                > properties.maxFileSize().toBytes()) {

            throw new ExcelValidationException(
                    "Excel file exceeds maximum allowed size"
            );
        }
    }
}