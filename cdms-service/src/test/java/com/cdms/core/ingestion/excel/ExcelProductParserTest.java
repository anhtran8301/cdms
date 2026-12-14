package com.cdms.core.ingestion.excel;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.function.Consumer;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.AfterEach;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.util.unit.DataSize;

import com.fasterxml.jackson.databind.ObjectMapper;

import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;

class ExcelProductParserTest {

    private ValidatorFactory validatorFactory;

    private ExcelProductParser parser;

    @BeforeEach
    void setUp() {

        validatorFactory =
                Validation.buildDefaultValidatorFactory();

        var properties = new ExcelUploadProperties(
                DataSize.ofMegabytes(10),
                3,
                "Products"
        );

        parser = new ExcelProductParser(
                new ExcelFileValidator(properties),
                properties,
                new ExcelHeaderResolver(),
                new ExcelCellReader(new ObjectMapper()),
                validatorFactory.getValidator()
        );
    }

    @AfterEach
    void tearDown() {

        validatorFactory.close();
    }

    @Test
    void shouldParseValidWorkbook() throws IOException {

        var file = workbook(sheet -> {

            createHeaders(sheet);
            createProductRow(sheet, 1, 1, 11);
        });

        var result = parser.parse(file);

        assertEquals(1L, result.totalRows());
        assertEquals(1L, result.validRowCount());
        assertEquals(0L, result.invalidRowCount());

        var parsedRow = result.validRows().getFirst();

        assertEquals(2, parsedRow.rowNumber());

        var event = parsedRow.product();

        assertEquals(11L, event.sourceVersion());
        assertEquals(1, event.product().productId());
        assertEquals("Red", event.product().color());
        assertEquals(
                List.of("PCS"),
                event.product().units()
        );

        assertTrue(
                event.product().categories().isEmpty()
        );
    }

    @Test
    void shouldParseMultipleProducts()
            throws IOException {

        var file = workbook(sheet -> {

            createHeaders(sheet);

            createProductRow(sheet, 1, 1, 11);
            createProductRow(sheet, 2, 2, 1);
            createProductRow(sheet, 3, 3, 1);
        });

        var result = parser.parse(file);

        assertEquals(3L, result.validRowCount());
        assertEquals(0L, result.invalidRowCount());
    }

    @Test
    void shouldContinueAfterInvalidProductRow()
            throws IOException {

        var file = workbook(sheet -> {

            createHeaders(sheet);

            createProductRow(sheet, 1, 1, 11);

            createProductRow(sheet, 2, -1, 1);

            createProductRow(sheet, 3, 3, 1);
        });

        var result = parser.parse(file);

        assertEquals(3L, result.totalRows());
        assertEquals(2L, result.validRowCount());
        assertEquals(1L, result.invalidRowCount());

        assertEquals(
                3,
                result.errors().getFirst().rowNumber()
        );
    }

    @Test
    void shouldRejectMissingRequiredHeader()
            throws IOException {

        var file = workbook(sheet -> {

            var header = createHeaders(sheet);

            header.removeCell(header.getCell(0));
        });

        assertThrows(
                ExcelValidationException.class,
                () -> parser.parse(file)
        );
    }

    @Test
    void shouldRejectDuplicateHeader()
            throws IOException {

        var file = workbook(sheet -> {

            var header = createHeaders(sheet);

            header.createCell(15)
                    .setCellValue("productId");
        });

        assertThrows(
                ExcelValidationException.class,
                () -> parser.parse(file)
        );
    }

    @Test
    void shouldRejectUnknownHeader()
            throws IOException {

        var file = workbook(sheet -> {

            var header = createHeaders(sheet);

            header.createCell(15)
                    .setCellValue("unknownColumn");
        });

        assertThrows(
                ExcelValidationException.class,
                () -> parser.parse(file)
        );
    }

    @Test
    void shouldSupportReorderedHeaders()
            throws IOException {

        var file = workbook(sheet -> {

            Row header = createHeaders(sheet);

            header.getCell(0)
                    .setCellValue("sourceVersion");

            header.getCell(1)
                    .setCellValue("productId");

            Row row =
                    createProductRow(sheet, 1, 1, 11);

            row.getCell(0).setCellValue(11);
            row.getCell(1).setCellValue(1);
        });

        var result = parser.parse(file);

        assertEquals(1L, result.validRowCount());

        var product =
                result.validRows().getFirst().product();

        assertEquals(1, product.product().productId());
        assertEquals(11L, product.sourceVersion());
    }

    @Test
    void shouldRejectMissingWorksheet()
            throws IOException {

        var file = workbook("InvalidSheet", sheet -> {

            createHeaders(sheet);
        });

        assertThrows(
                ExcelValidationException.class,
                () -> parser.parse(file)
        );
    }

    @Test
    void shouldRejectExceededRowLimit()
            throws IOException {

        var file = workbook(sheet -> {

            createHeaders(sheet);

            for (int i = 1; i <= 4; i++) {
                createProductRow(sheet, i, i, 1);
            }
        });

        assertThrows(
                ExcelValidationException.class,
                () -> parser.parse(file)
        );
    }

    @Test
    void shouldSkipEmptyRows()
            throws IOException {

        var file = workbook(sheet -> {

            createHeaders(sheet);

            sheet.createRow(1);

            createProductRow(sheet, 2, 1, 11);
        });

        var result = parser.parse(file);

        assertEquals(1L, result.totalRows());

        assertEquals(
                3,
                result.validRows().getFirst().rowNumber()
        );
    }

    @Test
    void shouldRejectInvalidBoolean()
            throws IOException {

        var file = workbook(sheet -> {

            createHeaders(sheet);

            var row =
                    createProductRow(sheet, 1, 1, 11);

            row.getCell(7).setCellValue("yes");
        });

        var result = parser.parse(file);

        assertEquals(1L, result.invalidRowCount());
        assertEquals(0L, result.validRowCount());
    }

    @Test
    void shouldRejectInvalidTimestamp()
            throws IOException {

        var file = workbook(sheet -> {

            createHeaders(sheet);

            var row =
                    createProductRow(sheet, 1, 1, 11);

            row.getCell(2)
                    .setCellValue("not-a-timestamp");
        });

        assertEquals(
                1L,
                parser.parse(file).invalidRowCount()
        );
    }

    @Test
    void shouldRejectInvalidJsonArray()
            throws IOException {

        var file = workbook(sheet -> {

            createHeaders(sheet);

            var row =
                    createProductRow(sheet, 1, 1, 11);

            row.getCell(13)
                    .setCellValue("{invalid-json}");
        });

        assertEquals(
                1L,
                parser.parse(file).invalidRowCount()
        );
    }

    @Test
    void shouldRejectFormulaCells()
            throws IOException {

        var file = workbook(sheet -> {

            createHeaders(sheet);

            var row =
                    createProductRow(sheet, 1, 1, 11);

            row.getCell(0)
                    .setCellFormula("1+1");
        });

        assertEquals(
                1L,
                parser.parse(file).invalidRowCount()
        );
    }

    @Test
    void shouldPreserveLargeSourceVersionAsText()
            throws IOException {

        var file = workbook(sheet -> {

            createHeaders(sheet);

            var row =
                    createProductRow(sheet, 1, 1, 11);

            row.getCell(1).setCellValue(
                    Long.toString(Long.MAX_VALUE)
            );
        });

        var result = parser.parse(file);

        assertEquals(1L, result.validRowCount());

        assertEquals(
                Long.MAX_VALUE,
                result.validRows()
                        .getFirst()
                        .product()
                        .sourceVersion()
        );
    }

    @Test
    void shouldPreserveNullAndEmptyArrays()
            throws IOException {

        var file = workbook(sheet -> {

            createHeaders(sheet);

            var row =
                    createProductRow(sheet, 1, 1, 11);

            row.getCell(13).setBlank();

            row.getCell(14).setCellValue("[]");
        });

        var result = parser.parse(file);

        var product = result.validRows()
                .getFirst()
                .product()
                .product();

        assertNull(product.units());

        assertNotNull(product.categories());

        assertTrue(product.categories().isEmpty());
    }

    @Test
    void shouldRejectCorruptedWorkbook() {

        var file = new MockMultipartFile(
                "file",
                "products.xlsx",
                "application/octet-stream",
                new byte[]{1, 2, 3, 4}
        );

        assertThrows(
                ExcelValidationException.class,
                () -> parser.parse(file)
        );
    }

    private MockMultipartFile workbook(
            Consumer<Sheet> writer
    ) throws IOException {

        return workbook("Products", writer);
    }

    private MockMultipartFile workbook(
            String sheetName,
            Consumer<Sheet> writer
    ) throws IOException {

        try (
                var workbook = new XSSFWorkbook();
                var output = new ByteArrayOutputStream()
        ) {

            Sheet sheet =
                    workbook.createSheet(sheetName);

            writer.accept(sheet);

            workbook.write(output);

            return new MockMultipartFile(
                    "file",
                    "products.xlsx",
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                    output.toByteArray()
            );
        }
    }

    private Row createHeaders(Sheet sheet) {

        Row header = sheet.createRow(0);

        var columns = ExcelProductColumn.values();

        for (int i = 0; i < columns.length; i++) {

            header.createCell(i)
                    .setCellValue(columns[i].header());
        }

        return header;
    }

    private Row createProductRow(
            Sheet sheet,
            int rowIndex,
            int productId,
            long sourceVersion
    ) {

        Row row = sheet.createRow(rowIndex);

        row.createCell(0).setCellValue(productId);

        row.createCell(1).setCellValue(
                Long.toString(sourceVersion)
        );

        row.createCell(2).setCellValue(
                "2026-12-14T03:57:30Z"
        );

        row.createCell(3).setCellValue(
                "PHONE-" + productId
        );

        row.createCell(4).setCellValue(
                "PARTNER-" + productId
        );

        row.createCell(5).setCellValue("iPhone 15");

        row.createCell(6).setCellValue("Single");

        row.createCell(7).setCellValue(true);

        row.createCell(8).setCellValue(false);

        row.createCell(9).setCellValue("Red");

        row.createCell(10).setBlank();

        row.createCell(11).setBlank();

        row.createCell(12).setCellValue(true);

        row.createCell(13).setCellValue("[\"PCS\"]");

        row.createCell(14).setCellValue("[]");

        return row;
    }
}