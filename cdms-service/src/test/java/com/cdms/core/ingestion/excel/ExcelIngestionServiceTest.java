
package com.cdms.core.ingestion.excel;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.mock.web.MockMultipartFile;

import com.cdms.contract.product.ProductDto;
import com.cdms.contract.product.VersionedProductDto;
import com.cdms.core.change.domain.IngestionSource;
import com.cdms.core.change.domain.ProductEvent;
import com.cdms.core.inbox.application.InboxSubmissionService;
import com.cdms.core.inbox.domain.InboxStatus;
import com.cdms.core.inbox.domain.InboxSubmissionResult;

import jakarta.validation.ConstraintViolationException;

class ExcelIngestionServiceTest {

    private static final Instant NOW =
            Instant.parse("2026-12-14T04:30:00Z");

    private final ExcelProductParser parser =
            mock(ExcelProductParser.class);

    private final InboxSubmissionService submissionService =
            mock(InboxSubmissionService.class);

    private final ExcelIngestionService service =
            new ExcelIngestionService(
                    parser,
                    submissionService,
                    Clock.fixed(NOW, ZoneOffset.UTC)
            );

    private final MockMultipartFile file =
            new MockMultipartFile(
                    "file",
                    "products.xlsx",
                    "application/octet-stream",
                    new byte[]{1}
            );

    // TC01
    @Test
    void shouldSubmitValidRows() {

        when(parser.parse(file))
                .thenReturn(
                        new ExcelParseResult(
                                List.of(
                                        row(2, 1),
                                        row(3, 2)
                                ),
                                List.of()
                        )
                );

        when(submissionService.submit(any()))
                .thenReturn(
                        accepted(101L),
                        accepted(102L)
                );

        var summary = service.ingest(file);

        assertEquals("products.xlsx", summary.filename());

        assertEquals(2L, summary.totalRows());
        assertEquals(2L, summary.submittedRows());
        assertEquals(0L, summary.failedRows());

        assertEquals(2L, summary.newlyAccepted());
        assertEquals(0L, summary.duplicateSubmissions());

        assertTrue(summary.errors().isEmpty());

        verify(parser).parse(file);

        verify(submissionService, times(2))
                .submit(any());
    }

    // TC02
    @Test
    void shouldPreserveParserErrors() {

        var error = new ExcelRowError(
                3,
                null,
                "INVALID_ROW",
                "Invalid product ID"
        );

        when(parser.parse(file))
                .thenReturn(
                        new ExcelParseResult(
                                List.of(row(2, 1)),
                                List.of(error)
                        )
                );

        when(submissionService.submit(any()))
                .thenReturn(accepted(101L));

        var summary = service.ingest(file);

        assertEquals(2L, summary.totalRows());
        assertEquals(1L, summary.submittedRows());
        assertEquals(1L, summary.failedRows());

        assertEquals(1L, summary.newlyAccepted());
        assertEquals(0L, summary.duplicateSubmissions());

        assertEquals(
                error,
                summary.errors().getFirst()
        );

        verify(submissionService, times(1))
                .submit(any());
    }

    // TC03
    @Test
    void shouldCreateExcelProductEvent() {

        var parsedRow = row(2, 1);

        when(parser.parse(file))
                .thenReturn(
                        new ExcelParseResult(
                                List.of(parsedRow),
                                List.of()
                        )
                );

        when(submissionService.submit(any()))
                .thenReturn(accepted(101L));

        service.ingest(file);

        var captor = ArgumentCaptor.forClass(
                ProductEvent.class
        );

        verify(submissionService)
                .submit(captor.capture());

        var event = captor.getValue();

        assertEquals(
                IngestionSource.EXCEL,
                event.source()
        );

        assertEquals(
                parsedRow.product(),
                event.data()
        );

        assertEquals(NOW, event.receivedAt());
    }

    // TC04
    @Test
    void shouldAggregateSubmissionResults() {

        when(parser.parse(file))
                .thenReturn(
                        new ExcelParseResult(
                                List.of(
                                        row(2, 1),
                                        row(3, 2),
                                        row(4, 3)
                                ),
                                List.of()
                        )
                );

        when(submissionService.submit(any()))
                .thenReturn(
                        accepted(101L),
                        duplicate(
                                102L,
                                InboxStatus.COMPLETED
                        ),
                        duplicate(
                                103L,
                                InboxStatus.PENDING
                        )
                );

        var summary = service.ingest(file);

        assertEquals(3L, summary.totalRows());
        assertEquals(3L, summary.submittedRows());
        assertEquals(0L, summary.failedRows());

        assertEquals(1L, summary.newlyAccepted());
        assertEquals(2L, summary.duplicateSubmissions());

        assertTrue(summary.errors().isEmpty());

        verify(submissionService, times(3))
                .submit(any());
    }

    // TC05
    @Test
    void shouldContinueAfterDomainValidationFailure() {

        when(parser.parse(file))
                .thenReturn(
                        new ExcelParseResult(
                                List.of(
                                        row(2, 1),
                                        row(3, 2)
                                ),
                                List.of()
                        )
                );

        when(submissionService.submit(any()))
                .thenThrow(
                        new ConstraintViolationException(
                                "Invalid product",
                                Set.of()
                        )
                )
                .thenReturn(accepted(102L));

        var summary = service.ingest(file);

        assertEquals(2L, summary.totalRows());
        assertEquals(1L, summary.submittedRows());
        assertEquals(1L, summary.failedRows());

        assertEquals(1L, summary.newlyAccepted());
        assertEquals(0L, summary.duplicateSubmissions());

        var error = summary.errors().getFirst();

        assertEquals(2, error.rowNumber());
        assertEquals(1, error.productId());

        assertEquals(
                "INVALID_PRODUCT",
                error.errorCode()
        );

        verify(submissionService, times(2))
                .submit(any());
    }

    // TC06
    @Test
    void shouldStopOnDatabaseFailure() {

        when(parser.parse(file))
                .thenReturn(
                        new ExcelParseResult(
                                List.of(
                                        row(2, 1),
                                        row(3, 2)
                                ),
                                List.of()
                        )
                );

        when(submissionService.submit(any()))
                .thenThrow(
                        new DataAccessResourceFailureException(
                                "Database unavailable"
                        )
                );

        assertThrows(
                DataAccessResourceFailureException.class,
                () -> service.ingest(file)
        );

        verify(submissionService, times(1))
                .submit(any());
    }

    // TC07
    @Test
    void shouldNotSubmitInvalidWorkbook() {

        when(parser.parse(file))
                .thenThrow(
                        new ExcelValidationException(
                                "Invalid workbook"
                        )
                );

        assertThrows(
                ExcelValidationException.class,
                () -> service.ingest(file)
        );

        verifyNoInteractions(submissionService);
    }

    // TC08
    @Test
    void shouldHandleWorkbookWithoutDataRows() {

        when(parser.parse(file))
                .thenReturn(
                        new ExcelParseResult(
                                List.of(),
                                List.of()
                        )
                );

        var summary = service.ingest(file);

        assertEquals(0L, summary.totalRows());
        assertEquals(0L, summary.submittedRows());
        assertEquals(0L, summary.failedRows());

        assertEquals(0L, summary.newlyAccepted());
        assertEquals(0L, summary.duplicateSubmissions());

        assertTrue(summary.errors().isEmpty());

        verifyNoInteractions(submissionService);
    }

    // TC09 - New
    @Test
    void shouldCountDuplicatesRegardlessOfInboxStatus() {

        when(parser.parse(file))
                .thenReturn(
                        new ExcelParseResult(
                                List.of(
                                        row(2, 1),
                                        row(3, 2),
                                        row(4, 3),
                                        row(5, 4)
                                ),
                                List.of()
                        )
                );

        when(submissionService.submit(any()))
                .thenReturn(
                        duplicate(
                                101L,
                                InboxStatus.PENDING
                        ),
                        duplicate(
                                102L,
                                InboxStatus.COMPLETED
                        ),
                        duplicate(
                                103L,
                                InboxStatus.RETRY
                        ),
                        duplicate(
                                104L,
                                InboxStatus.DEAD
                        )
                );

        var summary = service.ingest(file);

        assertEquals(4L, summary.totalRows());
        assertEquals(4L, summary.submittedRows());
        assertEquals(0L, summary.failedRows());

        assertEquals(0L, summary.newlyAccepted());
        assertEquals(4L, summary.duplicateSubmissions());

        assertTrue(summary.errors().isEmpty());

        verify(submissionService, times(4))
                .submit(any());
    }

    // TC10 - New
    @Test
    void shouldStopAfterPartialSubmissionFailure() {

        when(parser.parse(file))
                .thenReturn(
                        new ExcelParseResult(
                                List.of(
                                        row(2, 1),
                                        row(3, 2),
                                        row(4, 3)
                                ),
                                List.of()
                        )
                );

        when(submissionService.submit(any()))
                .thenReturn(accepted(101L))
                .thenThrow(
                        new DataAccessResourceFailureException(
                                "Database unavailable"
                        )
                );

        assertThrows(
                DataAccessResourceFailureException.class,
                () -> service.ingest(file)
        );

        var captor = ArgumentCaptor.forClass(
                ProductEvent.class
        );

        verify(submissionService, times(2))
                .submit(captor.capture());

        var events = captor.getAllValues();

        assertEquals(1, events.get(0).productId());
        assertEquals(2, events.get(1).productId());

        // Product 3 must not be submitted after failure.
    }

    // TC11 - New
    @Test
    void shouldSortParserAndValidationErrorsByRowNumber() {

        var parserError = new ExcelRowError(
                5,
                -1,
                "INVALID_ROW",
                "Invalid product ID"
        );

        when(parser.parse(file))
                .thenReturn(
                        new ExcelParseResult(
                                List.of(
                                        row(2, 1),
                                        row(3, 2),
                                        row(4, 3)
                                ),
                                List.of(parserError)
                        )
                );

        when(submissionService.submit(any()))
                .thenThrow(
                        new ConstraintViolationException(
                                "Invalid product",
                                Set.of()
                        )
                )
                .thenReturn(
                        accepted(102L),
                        accepted(103L)
                );

        var summary = service.ingest(file);

        assertEquals(4L, summary.totalRows());
        assertEquals(2L, summary.submittedRows());
        assertEquals(2L, summary.failedRows());

        assertEquals(2L, summary.newlyAccepted());
        assertEquals(0L, summary.duplicateSubmissions());

        assertEquals(2, summary.errors().size());

        assertEquals(
                List.of(2, 5),
                summary.errors()
                        .stream()
                        .map(ExcelRowError::rowNumber)
                        .toList()
        );

        assertEquals(
                "INVALID_PRODUCT",
                summary.errors().get(0).errorCode()
        );

        assertEquals(
                "INVALID_ROW",
                summary.errors().get(1).errorCode()
        );

        verify(submissionService, times(3))
                .submit(any());
    }

    // ==================================================
    // Helper methods
    // ==================================================

    private ExcelParsedRow row(
            int rowNumber,
            int productId
    ) {

        return new ExcelParsedRow(
                rowNumber,

                new VersionedProductDto(
                        10L,
                        NOW,

                        new ProductDto(
                                productId,
                                "SKU-" + productId,
                                "PARTNER-" + productId,
                                "Test Product",
                                "Single",
                                true,
                                false,
                                "Red",
                                null,
                                null,
                                true,
                                List.of("PCS"),
                                List.of()
                        )
                )
        );
    }

    private InboxSubmissionResult accepted(
            long inboxId
    ) {

        return new InboxSubmissionResult(
                inboxId,
                true,
                InboxStatus.PENDING
        );
    }

    private InboxSubmissionResult duplicate(
            long inboxId,
            InboxStatus status
    ) {

        return new InboxSubmissionResult(
                inboxId,
                false,
                status
        );
    }
}
