package com.cdms.core.ingestion.excel;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import org.junit.jupiter.api.Test;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.util.unit.DataSize;

class ExcelFileValidatorTest {

    private final ExcelFileValidator validator =
            new ExcelFileValidator(
                    new ExcelUploadProperties(
                            DataSize.ofMegabytes(10),
                            10000,
                            "Products"
                    )
            );

    @Test
    void shouldAcceptXlsxFile() {

        var file = new MockMultipartFile(
                "file",
                "products.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                new byte[]{1, 2, 3}
        );

        assertDoesNotThrow(
                () -> validator.validate(file)
        );
    }

    @Test
    void shouldAcceptUppercaseExtension() {

        var file = new MockMultipartFile(
                "file",
                "PRODUCTS.XLSX",
                "application/octet-stream",
                new byte[]{1}
        );

        assertDoesNotThrow(
                () -> validator.validate(file)
        );
    }

    @Test
    void shouldRejectNullFile() {

        assertThrows(
                ExcelValidationException.class,
                () -> validator.validate(null)
        );
    }

    @Test
    void shouldRejectEmptyFile() {

        var file = new MockMultipartFile(
                "file",
                "products.xlsx",
                null,
                new byte[0]
        );

        assertThrows(
                ExcelValidationException.class,
                () -> validator.validate(file)
        );
    }

    @Test
    void shouldRejectUnsupportedExtension() {

        var file = new MockMultipartFile(
                "file",
                "products.csv",
                "text/csv",
                new byte[]{1}
        );

        assertThrows(
                ExcelValidationException.class,
                () -> validator.validate(file)
        );
    }

    @Test
    void shouldRejectMissingFilename() {

        var file = new MockMultipartFile(
                "file",
                "",
                null,
                new byte[]{1}
        );

        assertThrows(
                ExcelValidationException.class,
                () -> validator.validate(file)
        );
    }

    @Test
    void shouldRejectOversizedFile() {

        var file = mock(
                org.springframework.web.multipart.MultipartFile.class
        );

        when(file.isEmpty()).thenReturn(false);

        when(file.getOriginalFilename())
                .thenReturn("products.xlsx");

        when(file.getSize())
                .thenReturn(
                        DataSize.ofMegabytes(10)
                                .toBytes() + 1
                );

        assertThrows(
                ExcelValidationException.class,
                () -> validator.validate(file)
        );
    }

    @Test
    void shouldAcceptFileAtMaximumSize() {

        var file = mock(
                org.springframework.web.multipart.MultipartFile.class
        );

        when(file.isEmpty()).thenReturn(false);

        when(file.getOriginalFilename())
                .thenReturn("products.xlsx");

        when(file.getSize())
                .thenReturn(
                        DataSize.ofMegabytes(10).toBytes()
                );

        assertDoesNotThrow(
                () -> validator.validate(file)
        );
    }
}