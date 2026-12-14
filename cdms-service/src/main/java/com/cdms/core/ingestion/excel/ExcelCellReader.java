package com.cdms.core.ingestion.excel;

import com.cdms.contract.product.ProductCategoryDto;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;

import org.springframework.stereotype.Component;

import java.math.BigDecimal;

import java.time.Instant;
import java.time.format.DateTimeParseException;

import java.util.List;

@Component
public class ExcelCellReader {

    private static final long MAX_SAFE_EXCEL_INTEGER =
            999_999_999_999_999L;

    private final ObjectMapper objectMapper;

    public ExcelCellReader(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public boolean isBlank(Cell cell) {

        if (cell == null
                || cell.getCellType() == CellType.BLANK) {

            return true;
        }

        return cell.getCellType() == CellType.STRING
                && cell.getStringCellValue().isEmpty();
    }

    public String readString(
            Cell cell,
            ExcelProductColumn column
    ) {

        if (isBlank(cell)) {

            if (column.required()) {
                throw invalid(column, "Value is required");
            }

            return null;
        }

        if (cell.getCellType() != CellType.STRING) {

            throw invalid(
                    column,
                    "Expected a text cell"
            );
        }

        return cell.getStringCellValue();
    }

    public Integer readInteger(
            Cell cell,
            ExcelProductColumn column
    ) {

        Long value = readLong(cell, column);

        if (value == null) {
            return null;
        }

        try {

            return Math.toIntExact(value);

        } catch (ArithmeticException exception) {

            throw invalid(
                    column,
                    "Value exceeds integer range"
            );
        }
    }

    public Long readLong(
            Cell cell,
            ExcelProductColumn column
    ) {

        if (isBlank(cell)) {

            if (column.required()) {
                throw invalid(column, "Value is required");
            }

            return null;
        }

        try {

            if (cell.getCellType() == CellType.STRING) {

                return Long.parseLong(
                        cell.getStringCellValue().trim()
                );
            }

            if (cell.getCellType() == CellType.NUMERIC) {

                double value =
                        cell.getNumericCellValue();

                if (!Double.isFinite(value)
                        || Math.abs(value)
                        > MAX_SAFE_EXCEL_INTEGER) {

                    throw invalid(
                            column,
                            "Large integer values must use text cells"
                    );
                }

                return BigDecimal
                        .valueOf(value)
                        .longValueExact();
            }

        } catch (NumberFormatException
                 | ArithmeticException exception) {

            throw invalid(
                    column,
                    "Expected a valid integer"
            );
        }

        throw invalid(
                column,
                "Expected an integer or numeric text"
        );
    }

    public Boolean readBoolean(
            Cell cell,
            ExcelProductColumn column
    ) {

        if (isBlank(cell)) {

            if (column.required()) {
                throw invalid(column, "Value is required");
            }

            return null;
        }

        if (cell.getCellType() == CellType.BOOLEAN) {

            return cell.getBooleanCellValue();
        }

        if (cell.getCellType() == CellType.STRING) {

            String value =
                    cell.getStringCellValue().trim();

            if ("true".equalsIgnoreCase(value)) {
                return true;
            }

            if ("false".equalsIgnoreCase(value)) {
                return false;
            }
        }

        throw invalid(
                column,
                "Expected true or false"
        );
    }

    public Instant readInstant(
            Cell cell,
            ExcelProductColumn column
    ) {

        String value = readString(cell, column);

        if (value == null) {
            return null;
        }

        try {

            return Instant.parse(value.trim());

        } catch (DateTimeParseException exception) {

            throw invalid(
                    column,
                    "Expected ISO-8601 timestamp"
            );
        }
    }

    public List<String> readUnits(Cell cell) {

        return readJson(
                cell,
                ExcelProductColumn.UNITS,
                new TypeReference<List<String>>() {}
        );
    }

    public List<ProductCategoryDto> readCategories(
            Cell cell
    ) {

        return readJson(
                cell,
                ExcelProductColumn.CATEGORIES,
                new TypeReference<List<ProductCategoryDto>>() {}
        );
    }

    private <T> T readJson(
            Cell cell,
            ExcelProductColumn column,
            TypeReference<T> type
    ) {

        String value = readString(cell, column);

        if (value == null) {
            return null;
        }

        try {

            var node = objectMapper.readTree(value);

            if (node == null || !node.isArray()) {

                throw invalid(
                        column,
                        "Expected a JSON array"
                );
            }

            for (var item : node) {

                if (item.isNull()) {
                    continue;
                }

                if (column == ExcelProductColumn.UNITS
                        && !item.isTextual()) {

                    throw invalid(
                            column,
                            "Units must contain strings or null"
                    );
                }

                if (column == ExcelProductColumn.CATEGORIES) {

                    if (!item.isObject()) {

                        throw invalid(
                                column,
                                "Categories must contain objects"
                        );
                    }

                    var fields = item.fields();

                    while (fields.hasNext()) {

                        var field = fields.next();

                        boolean knownField =
                                field.getKey()
                                        .equals("categoryCode")
                                || field.getKey()
                                        .equals("categoryName");

                        if (!knownField
                                || (!field.getValue().isNull()
                                && !field.getValue().isTextual())) {

                            throw invalid(
                                    column,
                                    "Invalid category field"
                            );
                        }
                    }
                }
            }

            return objectMapper
                    .readerFor(type)
                    .with(
                        com.fasterxml.jackson.databind
                                .DeserializationFeature
                                .FAIL_ON_TRAILING_TOKENS
                    )
                    .readValue(value);

        } catch (JsonProcessingException exception) {

            throw invalid(
                    column,
                    "Invalid JSON array"
            );
        }
    }

    private ExcelValidationException invalid(
            ExcelProductColumn column,
            String message
    ) {

        return new ExcelValidationException(
                column.header() + ": " + message
        );
    }
}