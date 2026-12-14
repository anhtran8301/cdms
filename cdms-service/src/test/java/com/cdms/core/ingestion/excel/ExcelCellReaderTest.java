package com.cdms.core.ingestion.excel;

import java.io.IOException;
import java.util.List;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.AfterEach;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static com.cdms.core.ingestion.excel.ExcelProductColumn.IS_ACTIVE;
import static com.cdms.core.ingestion.excel.ExcelProductColumn.PRODUCT_ID;
import static com.cdms.core.ingestion.excel.ExcelProductColumn.PRODUCT_NAME;
import static com.cdms.core.ingestion.excel.ExcelProductColumn.SKU;
import static com.cdms.core.ingestion.excel.ExcelProductColumn.SOURCE_VERSION;
import com.fasterxml.jackson.databind.ObjectMapper;

class ExcelCellReaderTest {

    private final ExcelCellReader reader =
            new ExcelCellReader(new ObjectMapper());

    private XSSFWorkbook workbook;

    private Row row;

    @BeforeEach
    void setUp() {

        workbook = new XSSFWorkbook();

        row = workbook.createSheet().createRow(0);
    }

    @AfterEach
    void tearDown() throws IOException {

        workbook.close();
    }

    @Test
    void shouldReadNumericInteger() {

        var cell = row.createCell(0);

        cell.setCellValue(123);

        assertEquals(
                123,
                reader.readInteger(cell, PRODUCT_ID)
        );
    }

    @Test
    void shouldRejectFractionalInteger() {

        var cell = row.createCell(0);

        cell.setCellValue(123.5);

        assertThrows(
                ExcelValidationException.class,
                () -> reader.readInteger(
                        cell, PRODUCT_ID)
        );
    }

    @Test
    void shouldRejectIntegerOverflow() {

        var cell = row.createCell(0);

        cell.setCellValue("2147483648");

        assertThrows(
                ExcelValidationException.class,
                () -> reader.readInteger(
                        cell, PRODUCT_ID)
        );
    }

    @Test
    void shouldRejectUnsafeNumericLong() {

        var cell = row.createCell(0);

        cell.setCellValue(1_000_000_000_000_000D);

        assertThrows(
                ExcelValidationException.class,
                () -> reader.readLong(
                        cell, SOURCE_VERSION)
        );
    }

    @Test
    void shouldPreserveLeadingZeros() {

        var cell = row.createCell(0);

        cell.setCellValue("00123");

        assertEquals(
                "00123",
                reader.readString(cell, SKU)
        );
    }

    @Test
    void shouldPreserveBusinessWhitespace() {

        var cell = row.createCell(0);

        cell.setCellValue(" Product Name ");

        assertEquals(
                " Product Name ",
                reader.readString(cell, PRODUCT_NAME)
        );
    }

    @Test
    void shouldReadTextBoolean() {

        var cell = row.createCell(0);

        cell.setCellValue("TRUE");

        assertTrue(
                reader.readBoolean(cell, IS_ACTIVE)
        );
    }

    @Test
    void shouldRejectMissingRequiredCell() {

        assertThrows(
                ExcelValidationException.class,
                () -> reader.readLong(
                        null, SOURCE_VERSION)
        );
    }

    @Test
    void shouldParseUnitsArray() {

        var cell = row.createCell(0);

        cell.setCellValue("[\"PCS\",\"BOX\"]");

        assertEquals(
                List.of("PCS", "BOX"),
                reader.readUnits(cell)
        );
    }

    @Test
    void shouldParseCategoriesArray() {

        var cell = row.createCell(0);

        cell.setCellValue("""
                [
                    {
                        "categoryCode": "PHONE",
                        "categoryName": "Smartphones"
                    }
                ]
                """);

        var categories =
                reader.readCategories(cell);

        assertEquals(1, categories.size());

        assertEquals(
                "PHONE",
                categories.getFirst().categoryCode()
        );

        assertEquals(
                "Smartphones",
                categories.getFirst().categoryName()
        );
    }

    @Test
    void shouldRejectNonStringUnit() {

        var cell = row.createCell(0);

        cell.setCellValue("[123]");

        assertThrows(
                ExcelValidationException.class,
                () -> reader.readUnits(cell)
        );
    }

    @Test
    void shouldRejectTrailingJsonContent() {

        var cell = row.createCell(0);

        cell.setCellValue("[] {}");

        assertThrows(
                ExcelValidationException.class,
                () -> reader.readUnits(cell)
        );
    }
}