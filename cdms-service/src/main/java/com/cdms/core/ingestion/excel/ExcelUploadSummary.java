package com.cdms.core.ingestion.excel;

import java.util.List;
import java.util.Objects;

public record ExcelUploadSummary(

        String filename,

        long totalRows,

        long submittedRows,

        long failedRows,

        long newlyAccepted,

        long duplicateSubmissions,

        List<ExcelRowError> errors,

        long durationMs

) {

    public ExcelUploadSummary {

        Objects.requireNonNull(filename);
        Objects.requireNonNull(errors);

        errors = List.copyOf(errors);

        if (totalRows < 0
                || submittedRows < 0
                || failedRows < 0
                || newlyAccepted < 0
                || duplicateSubmissions < 0
                || durationMs < 0) {

            throw new IllegalArgumentException(
                    "Excel upload counters must not be negative"
            );
        }

        if (submittedRows + failedRows != totalRows) {

            throw new IllegalArgumentException(
                    "Submitted and failed rows must match total rows"
            );
        }

        if (newlyAccepted + duplicateSubmissions
                != submittedRows) {

            throw new IllegalArgumentException(
                    "Submission counters must match submitted rows"
            );
        }

        if (errors.size() != failedRows) {

            throw new IllegalArgumentException(
                    "Error count must match failed rows"
            );
        }
    }
}