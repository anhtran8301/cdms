package com.cdms.core.ingestion.excel;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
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
import com.cdms.core.change.application.ProductProcessingService;
import com.cdms.core.change.domain.IngestionSource;
import com.cdms.core.change.domain.ProcessingOutcome;
import com.cdms.core.change.domain.ProcessingResult;
import com.cdms.core.change.domain.ProductEvent;

import jakarta.validation.ConstraintViolationException;

class ExcelIngestionServiceTest {

    private static final Instant NOW =
            Instant.parse("2026-12-14T04:30:00Z");

    private final ExcelProductParser parser =
            mock(ExcelProductParser.class);

    private final ProductProcessingService processingService =
            mock(ProductProcessingService.class);

    private final ExcelIngestionService service =
            new ExcelIngestionService(
                    parser,
                    processingService,
                    Clock.fixed(NOW, ZoneOffset.UTC)
            );

    private final MockMultipartFile file =
            new MockMultipartFile(
                    "file",
                    "products.xlsx",
                    "application/octet-stream",
                    new byte[]{1}
            );

    @Test
    void shouldProcessValidRows() {

        when(parser.parse(file))
                .thenReturn(new ExcelParseResult(
                        List.of(row(2, 1), row(3, 2)),
                        List.of()
                ));

        when(processingService.process(any()))
                .thenReturn(
                        outcome(1, ProcessingResult.NEW),
                        outcome(2, ProcessingResult.NEW)
                );

        var summary = service.ingest(file);

        assertEquals(2L, summary.totalRows());
        assertEquals(2L, summary.processedRows());
        assertEquals(0L, summary.failedRows());

        assertEquals(
                2L,
                summary.count(ProcessingResult.NEW)
        );

        verify(processingService, times(2))
                .process(any());
    }

    @Test
    void shouldPreserveParserErrors() {

        var error = new ExcelRowError(
                3,
                null,
                "INVALID_ROW",
                "Invalid product ID"
        );

        when(parser.parse(file))
                .thenReturn(new ExcelParseResult(
                        List.of(row(2, 1)),
                        List.of(error)
                ));

        when(processingService.process(any()))
                .thenReturn(
                        outcome(1, ProcessingResult.NEW)
                );

        var summary = service.ingest(file);

        assertEquals(2L, summary.totalRows());
        assertEquals(1L, summary.processedRows());
        assertEquals(1L, summary.failedRows());

        assertEquals(
                error,
                summary.errors().getFirst()
        );
    }

    @Test
    void shouldCreateExcelProductEvent() {

        var parsedRow = row(2, 1);

        when(parser.parse(file))
                .thenReturn(new ExcelParseResult(
                        List.of(parsedRow),
                        List.of()
                ));

        when(processingService.process(any()))
                .thenReturn(
                        outcome(1, ProcessingResult.NEW)
                );

        service.ingest(file);

        var captor = ArgumentCaptor.forClass(
                ProductEvent.class
        );

        verify(processingService)
                .process(captor.capture());

        var event = captor.getValue();

        assertEquals(
                IngestionSource.EXCEL,
                event.source()
        );

        assertEquals(parsedRow.product(), event.data());
        assertEquals(NOW, event.receivedAt());
    }

    @Test
    void shouldAggregateBusinessOutcomes() {

        when(parser.parse(file))
                .thenReturn(new ExcelParseResult(
                        List.of(
                                row(2, 1),
                                row(3, 2),
                                row(4, 3)
                        ),
                        List.of()
                ));

        when(processingService.process(any()))
                .thenReturn(
                        outcome(1, ProcessingResult.DUPLICATE),
                        outcome(2, ProcessingResult.STALE),
                        outcome(3, ProcessingResult.CONFLICT)
                );

        var summary = service.ingest(file);

        assertEquals(3L, summary.processedRows());
        assertEquals(0L, summary.failedRows());

        assertEquals(
                1L,
                summary.count(ProcessingResult.DUPLICATE)
        );

        assertEquals(
                1L,
                summary.count(ProcessingResult.STALE)
        );

        assertEquals(
                1L,
                summary.count(ProcessingResult.CONFLICT)
        );
    }

    @Test
    void shouldContinueAfterDomainValidationFailure() {

        when(parser.parse(file))
                .thenReturn(new ExcelParseResult(
                        List.of(
                                row(2, 1),
                                row(3, 2)
                        ),
                        List.of()
                ));

        when(processingService.process(any()))
                .thenThrow(
                        new ConstraintViolationException(
                                "Invalid product",
                                Set.of()
                        )
                )
                .thenReturn(
                        outcome(2, ProcessingResult.NEW)
                );

        var summary = service.ingest(file);

        assertEquals(2L, summary.totalRows());
        assertEquals(1L, summary.processedRows());
        assertEquals(1L, summary.failedRows());

        var error = summary.errors().getFirst();

        assertEquals(2, error.rowNumber());
        assertEquals(1, error.productId());
        assertEquals("INVALID_PRODUCT", error.errorCode());

        verify(processingService, times(2))
                .process(any());
    }

    @Test
    void shouldStopOnDatabaseFailure() {

        when(parser.parse(file))
                .thenReturn(new ExcelParseResult(
                        List.of(
                                row(2, 1),
                                row(3, 2)
                        ),
                        List.of()
                ));

        when(processingService.process(any()))
                .thenThrow(
                        new DataAccessResourceFailureException(
                                "Database unavailable"
                        )
                );

        assertThrows(
                DataAccessResourceFailureException.class,
                () -> service.ingest(file)
        );

        verify(processingService, times(1))
                .process(any());
    }

    @Test
    void shouldNotProcessInvalidWorkbook() {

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

        verifyNoInteractions(processingService);
    }

    @Test
    void shouldHandleWorkbookWithoutDataRows() {

        when(parser.parse(file))
                .thenReturn(new ExcelParseResult(
                        List.of(),
                        List.of()
                ));

        var summary = service.ingest(file);

        assertEquals(0L, summary.totalRows());
        assertEquals(0L, summary.processedRows());
        assertEquals(0L, summary.failedRows());

        verifyNoInteractions(processingService);
    }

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

    private ProcessingOutcome outcome(
            int productId,
            ProcessingResult result
    ) {

        Long previousVersion = switch (result) {
            case NEW -> null;
            case STALE -> 11L;
            case UPDATED, NO_CHANGE -> 9L;
            default -> 10L;
        };

        long currentVersion =
                result == ProcessingResult.STALE
                        ? 11L : 10L;

        return new ProcessingOutcome(
                productId,
                10L,
                previousVersion,
                currentVersion,
                result
        );
    }
}