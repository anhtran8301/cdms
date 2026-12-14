package com.cdms.core.ingestion.excel;

import java.util.List;

public record ExcelParseResult(

        List<ExcelParsedRow> validRows,

        List<ExcelRowError> errors

) {

    public ExcelParseResult {

        validRows = List.copyOf(validRows);
        errors = List.copyOf(errors);
    }

    public long totalRows() {

        return (long) validRows.size()
                + errors.size();
    }

    public long validRowCount() {

        return validRows.size();
    }

    public long invalidRowCount() {

        return errors.size();
    }
}