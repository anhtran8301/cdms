package com.cdms.core.ingestion.excel;

import java.util.Arrays;
import java.util.EnumMap;
import java.util.Map;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.springframework.stereotype.Component;

@Component
public class ExcelHeaderResolver {

    public Map<ExcelProductColumn, Integer> resolve(
            Row headerRow
    ) {

        if (headerRow == null) {

            throw new ExcelValidationException(
                    "Excel header row is missing"
            );
        }

        Map<ExcelProductColumn, Integer> columns =
                new EnumMap<>(ExcelProductColumn.class);

        for (Cell cell : headerRow) {

            if (cell.getCellType() == CellType.BLANK) {
                continue;
            }

            if (cell.getCellType() != CellType.STRING) {

                throw new ExcelValidationException(
                        "Excel headers must be text"
                );
            }

            String header =
                    cell.getStringCellValue().trim();

            if (header.isEmpty()) {
                continue;
            }

            ExcelProductColumn column =
                    Arrays.stream(
                            ExcelProductColumn.values()
                    )
                    .filter(candidate ->
                            candidate.header().equals(header))
                    .findFirst()
                    .orElseThrow(() ->
                            new ExcelValidationException(
                                    "Unknown header: " + header
                            )
                    );

            Integer previous = columns.putIfAbsent(
                    column,
                    cell.getColumnIndex()
            );

            if (previous != null) {

                throw new ExcelValidationException(
                        "Duplicate header: " + header
                );
            }
        }

        for (ExcelProductColumn column
                : ExcelProductColumn.values()) {

            if (column.required()
                    && !columns.containsKey(column)) {

                throw new ExcelValidationException(
                        "Missing required header: "
                                + column.header()
                );
            }
        }

        return Map.copyOf(columns);
    }
}