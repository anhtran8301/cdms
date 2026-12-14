package com.cdms.core.ingestion.excel;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Test;

import com.cdms.core.change.domain.ProcessingResult;

class ExcelUploadSummaryTest {

    @Test
    void shouldReturnProcessingCounters() {

        var summary = new ExcelUploadSummary(
                "products.xlsx",
                3,
                2,
                1,
                Map.of(
                        ProcessingResult.NEW, 1L,
                        ProcessingResult.DUPLICATE, 1L
                ),
                List.of(new ExcelRowError(
                        4,
                        null,
                        "INVALID_ROW",
                        "Invalid product"
                )),
                100
        );

        assertEquals(
                1L,
                summary.count(ProcessingResult.NEW)
        );

        assertEquals(
                1L,
                summary.count(ProcessingResult.DUPLICATE)
        );

        assertEquals(
                0L,
                summary.count(ProcessingResult.UPDATED)
        );
    }

    @Test
    void shouldDefensivelyCopyCollections() {

        var results =
                new EnumMap<ProcessingResult, Long>(
                        ProcessingResult.class
                );

        results.put(ProcessingResult.NEW, 1L);

        var errors = new ArrayList<ExcelRowError>();

        var summary = new ExcelUploadSummary(
                "products.xlsx",
                1, 1, 0,
                results,
                errors,
                10
        );

        results.clear();

        errors.add(new ExcelRowError(
                2, null, "INVALID", "Invalid row"
        ));

        assertEquals(
                1L,
                summary.count(ProcessingResult.NEW)
        );

        assertTrue(summary.errors().isEmpty());
    }

    @Test
    void shouldRejectInconsistentRowCounts() {

        assertThrows(
                IllegalArgumentException.class,
                () -> new ExcelUploadSummary(
                        "products.xlsx",
                        10, 2, 0,
                        Map.of(),
                        List.of(),
                        10
                )
        );
    }

    @Test
    void shouldRejectInconsistentResultCounts() {

        assertThrows(
                IllegalArgumentException.class,
                () -> new ExcelUploadSummary(
                        "products.xlsx",
                        2, 2, 0,
                        Map.of(ProcessingResult.NEW, 1L),
                        List.of(),
                        10
                )
        );
    }

    @Test
    void shouldRejectInconsistentErrorCounts() {

        assertThrows(
                IllegalArgumentException.class,
                () -> new ExcelUploadSummary(
                        "products.xlsx",
                        1, 0, 1,
                        Map.of(),
                        List.of(),
                        10
                )
        );
    }
}