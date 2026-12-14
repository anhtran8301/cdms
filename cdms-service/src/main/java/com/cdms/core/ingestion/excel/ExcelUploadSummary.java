package com.cdms.core.ingestion.excel;

import java.util.List;
import java.util.Map;

import com.cdms.core.change.domain.ProcessingResult;

public record ExcelUploadSummary(

        String filename,

        long totalRows,

        long processedRows,

        long failedRows,

        Map<ProcessingResult, Long> results,

        List<ExcelRowError> errors,

        long durationMs

) {

    public ExcelUploadSummary {

        results = Map.copyOf(results);
        errors = List.copyOf(errors);

        if (totalRows < 0
                || processedRows < 0
                || failedRows < 0
                || durationMs < 0) {

            throw new IllegalArgumentException(
                    "Summary counters must not be negative"
            );
        }

        if (totalRows != processedRows + failedRows) {

            throw new IllegalArgumentException(
                    "Total rows must equal processed and failed rows"
            );
        }

        if (results.values().stream()
                .anyMatch(count -> count < 0)) {

            throw new IllegalArgumentException(
                    "Result counters must not be negative"
            );
        }

        long resultCount = results.values()
                .stream()
                .mapToLong(Long::longValue)
                .sum();

        if (resultCount != processedRows) {

            throw new IllegalArgumentException(
                    "Result counts must equal processed rows"
            );
        }

        if (errors.size() != failedRows) {

            throw new IllegalArgumentException(
                    "Error count must equal failed rows"
            );
        }
    }

    public long count(ProcessingResult result) {

        return results.getOrDefault(result, 0L);
    }
}