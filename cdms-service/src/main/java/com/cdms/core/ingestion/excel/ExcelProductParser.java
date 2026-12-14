package com.cdms.core.ingestion.excel;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.apache.poi.openxml4j.exceptions.NotOfficeXmlFileException;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import com.cdms.contract.product.ProductDto;
import com.cdms.contract.product.VersionedProductDto;
import static com.cdms.core.ingestion.excel.ExcelProductColumn.ASSET_TYPE;
import static com.cdms.core.ingestion.excel.ExcelProductColumn.CATEGORIES;
import static com.cdms.core.ingestion.excel.ExcelProductColumn.COLOR;
import static com.cdms.core.ingestion.excel.ExcelProductColumn.DESCRIPTION;
import static com.cdms.core.ingestion.excel.ExcelProductColumn.HAS_EXPIRATION;
import static com.cdms.core.ingestion.excel.ExcelProductColumn.HAS_SERIAL;
import static com.cdms.core.ingestion.excel.ExcelProductColumn.IS_ACTIVE;
import static com.cdms.core.ingestion.excel.ExcelProductColumn.PARTNER_SKU;
import static com.cdms.core.ingestion.excel.ExcelProductColumn.PRODUCT_ID;
import static com.cdms.core.ingestion.excel.ExcelProductColumn.PRODUCT_NAME;
import static com.cdms.core.ingestion.excel.ExcelProductColumn.SIZE;
import static com.cdms.core.ingestion.excel.ExcelProductColumn.SKU;
import static com.cdms.core.ingestion.excel.ExcelProductColumn.SOURCE_UPDATED_AT;
import static com.cdms.core.ingestion.excel.ExcelProductColumn.SOURCE_VERSION;
import static com.cdms.core.ingestion.excel.ExcelProductColumn.UNITS;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;

@Component
public class ExcelProductParser {

    private final ExcelFileValidator fileValidator;

    private final ExcelUploadProperties properties;

    private final ExcelHeaderResolver headerResolver;

    private final ExcelCellReader cellReader;

    private final Validator validator;

    public ExcelProductParser(
            ExcelFileValidator fileValidator,
            ExcelUploadProperties properties,
            ExcelHeaderResolver headerResolver,
            ExcelCellReader cellReader,
            Validator validator
    ) {

        this.fileValidator = fileValidator;
        this.properties = properties;
        this.headerResolver = headerResolver;
        this.cellReader = cellReader;
        this.validator = validator;
    }

    public ExcelParseResult parse(MultipartFile file) {

    fileValidator.validate(file);

    try (
            InputStream input = file.getInputStream();
            XSSFWorkbook workbook =
                    new XSSFWorkbook(input)
    ) {

        Sheet sheet = workbook.getSheet(
                properties.sheetName()
        );

        if (sheet == null) {

            throw new ExcelValidationException(
                    "Worksheet not found: "
                            + properties.sheetName()
            );
        }

        return parseSheet(sheet);

    } catch (ExcelValidationException exception) {

        throw exception;

    } catch (NotOfficeXmlFileException exception) {

        throw new ExcelValidationException(
                "File is not a valid XLSX workbook",
                exception
        );

    } catch (IOException | IllegalArgumentException exception) {

        throw new ExcelValidationException(
                "Unable to read XLSX workbook",
                exception
        );
    }
}

    private ExcelParseResult parseSheet(Sheet sheet) {

        Map<ExcelProductColumn, Integer> columns =
                headerResolver.resolve(sheet.getRow(0));

        if (sheet.getLastRowNum()
                > properties.maxRows()) {

            throw new ExcelValidationException(
                    "Excel exceeds maximum row limit: "
                            + properties.maxRows()
            );
        }

        List<ExcelParsedRow> validRows =
                new ArrayList<>();

        List<ExcelRowError> errors =
                new ArrayList<>();

        for (Row row : sheet) {

            if (row.getRowNum() == 0
                    || isEmptyRow(row)) {

                continue;
            }

            int rowNumber = row.getRowNum() + 1;

            Integer productId = null;

            try {

                validateRowStructure(row, columns);

                productId = cellReader.readInteger(
                        cell(row, columns, PRODUCT_ID),
                        PRODUCT_ID
                );

                VersionedProductDto product =
                        parseProduct(
                                row,
                                columns,
                                productId
                        );

                validateProduct(product);

                validRows.add(
                        new ExcelParsedRow(
                                rowNumber,
                                product
                        )
                );

            } catch (ExcelValidationException exception) {

                errors.add(new ExcelRowError(
                        rowNumber,
                        productId,
                        "INVALID_ROW",
                        exception.getMessage()
                ));
            }
        }

        return new ExcelParseResult(
                validRows,
                errors
        );
    }

    private VersionedProductDto parseProduct(
            Row row,
            Map<ExcelProductColumn, Integer> columns,
            Integer productId
    ) {

        ProductDto product = new ProductDto(

                productId,

                cellReader.readString(
                        cell(row, columns, SKU), SKU),

                cellReader.readString(
                        cell(row, columns, PARTNER_SKU),
                        PARTNER_SKU),

                cellReader.readString(
                        cell(row, columns, PRODUCT_NAME),
                        PRODUCT_NAME),

                cellReader.readString(
                        cell(row, columns, ASSET_TYPE),
                        ASSET_TYPE),

                cellReader.readBoolean(
                        cell(row, columns, HAS_SERIAL),
                        HAS_SERIAL),

                cellReader.readBoolean(
                        cell(row, columns, HAS_EXPIRATION),
                        HAS_EXPIRATION),

                cellReader.readString(
                        cell(row, columns, COLOR), COLOR),

                cellReader.readString(
                        cell(row, columns, SIZE), SIZE),

                cellReader.readString(
                        cell(row, columns, DESCRIPTION),
                        DESCRIPTION),

                cellReader.readBoolean(
                        cell(row, columns, IS_ACTIVE),
                        IS_ACTIVE),

                cellReader.readUnits(
                        cell(row, columns, UNITS)),

                cellReader.readCategories(
                        cell(row, columns, CATEGORIES))
        );

        return new VersionedProductDto(

                cellReader.readLong(
                        cell(row, columns, SOURCE_VERSION),
                        SOURCE_VERSION),

                cellReader.readInstant(
                        cell(row, columns, SOURCE_UPDATED_AT),
                        SOURCE_UPDATED_AT),

                product
        );
    }

    private void validateProduct(
            VersionedProductDto product
    ) {

        var violations = validator.validate(product);

        if (!violations.isEmpty()) {

            String message = violations.stream()
                    .map(this::formatViolation)
                    .sorted()
                    .collect(Collectors.joining("; "));

            throw new ExcelValidationException(message);
        }
    }

    private String formatViolation(
            ConstraintViolation<?> violation
    ) {

        return violation.getPropertyPath()
                + ": "
                + violation.getMessage();
    }

    private void validateRowStructure(
            Row row,
            Map<ExcelProductColumn, Integer> columns
    ) {

        for (Cell cell : row) {

            if (cellReader.isBlank(cell)) {
                continue;
            }

            if (cell.getCellType() == CellType.FORMULA
                    || cell.getCellType() == CellType.ERROR) {

                throw new ExcelValidationException(
                        "Formula and error cells are not supported"
                );
            }

            if (!columns.containsValue(
                    cell.getColumnIndex())) {

                throw new ExcelValidationException(
                        "Data exists under an unknown header"
                );
            }
        }
    }

    private boolean isEmptyRow(Row row) {

        for (Cell cell : row) {

            if (!cellReader.isBlank(cell)) {
                return false;
            }
        }

        return true;
    }

    private Cell cell(
            Row row,
            Map<ExcelProductColumn, Integer> columns,
            ExcelProductColumn column
    ) {

        Integer index = columns.get(column);

        if (index == null) {
            return null;
        }

        return row.getCell(
                index,
                Row.MissingCellPolicy.RETURN_BLANK_AS_NULL
        );
    }
}