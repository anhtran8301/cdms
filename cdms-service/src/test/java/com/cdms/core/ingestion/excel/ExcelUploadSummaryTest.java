
package com.cdms.core.ingestion.excel;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Test;

class ExcelUploadSummaryTest {

    // TC01
    @Test
    void shouldReturnSubmissionCounters() {

        var summary = new ExcelUploadSummary(
                "products.xlsx",
                3L,
                2L,
                1L,
                1L,
                1L,
                List.of(
                        new ExcelRowError(
                                4,
                                null,
                                "INVALID_ROW",
                                "Invalid product"
                        )
                ),
                100L
        );

        assertEquals("products.xlsx", summary.filename());

        assertEquals(3L, summary.totalRows());
        assertEquals(2L, summary.submittedRows());
        assertEquals(1L, summary.failedRows());

        assertEquals(1L, summary.newlyAccepted());
        assertEquals(1L, summary.duplicateSubmissions());

        assertEquals(1, summary.errors().size());
        assertEquals(100L, summary.durationMs());
    }

    // TC02
    @Test
    void shouldDefensivelyCopyCollections() {

        var errors = new ArrayList<ExcelRowError>();

        var summary = new ExcelUploadSummary(
                "products.xlsx",
                1L,
                1L,
                0L,
                1L,
                0L,
                errors,
                10L
        );

        errors.add(
                new ExcelRowError(
                        2,
                        null,
                        "INVALID_ROW",
                        "Invalid row"
                )
        );

        assertEquals(1L, summary.newlyAccepted());

        assertTrue(summary.errors().isEmpty());

        assertThrows(
                UnsupportedOperationException.class,
                () -> summary.errors().add(
                        new ExcelRowError(
                                3,
                                null,
                                "INVALID_ROW",
                                "Invalid row"
                        )
                )
        );
    }

    // TC03
    @Test
    void shouldRejectInconsistentRowCounts() {

        assertThrows(
                IllegalArgumentException.class,
                () -> new ExcelUploadSummary(
                        "products.xlsx",
                        10L,
                        2L,
                        0L,
                        2L,
                        0L,
                        List.of(),
                        10L
                )
        );
    }

    // TC04
    @Test
    void shouldRejectInconsistentSubmissionCounts() {

        assertThrows(
                IllegalArgumentException.class,
                () -> new ExcelUploadSummary(
                        "products.xlsx",
                        2L,
                        2L,
                        0L,
                        1L,
                        0L,
                        List.of(),
                        10L
                )
        );
    }

    // TC05
    @Test
    void shouldRejectInconsistentErrorCounts() {

        assertThrows(
                IllegalArgumentException.class,
                () -> new ExcelUploadSummary(
                        "products.xlsx",
                        1L,
                        0L,
                        1L,
                        0L,
                        0L,
                        List.of(),
                        10L
                )
        );
    }

    // TC06 - New
    @Test
    void shouldRejectNegativeCounters() {

        assertThrows(
                IllegalArgumentException.class,
                () -> new ExcelUploadSummary(
                        "products.xlsx",
                        0L,
                        0L,
                        0L,
                        -1L,
                        1L,
                        List.of(),
                        10L
                )
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> new ExcelUploadSummary(
                        "products.xlsx",
                        0L,
                        0L,
                        0L,
                        0L,
                        0L,
                        List.of(),
                        -1L
                )
        );
    }

    // TC07 - New
    @Test
    void shouldSupportEmptyUploadSummary() {

        var summary = new ExcelUploadSummary(
                "products.xlsx",
                0L,
                0L,
                0L,
                0L,
                0L,
                List.of(),
                0L
        );

        assertEquals(0L, summary.totalRows());
        assertEquals(0L, summary.submittedRows());
        assertEquals(0L, summary.failedRows());
        assertEquals(0L, summary.newlyAccepted());
        assertEquals(0L, summary.duplicateSubmissions());

        assertTrue(summary.errors().isEmpty());
    }
}
