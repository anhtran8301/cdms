
package com.cdms.core.ingestion.excel;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.concurrent.TimeUnit;

import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import com.cdms.core.change.domain.IngestionSource;
import com.cdms.core.change.domain.ProductEvent;
import com.cdms.core.inbox.application.InboxSubmissionService;

import jakarta.validation.ConstraintViolationException;

@Service
public class ExcelIngestionService {

    private final ExcelProductParser parser;

    private final InboxSubmissionService submissionService;

    private final Clock clock;

    public ExcelIngestionService(
            ExcelProductParser parser,
            InboxSubmissionService submissionService,
            Clock clock
    ) {

        this.parser = parser;
        this.submissionService = submissionService;
        this.clock = clock;
    }

    public ExcelUploadSummary ingest(
            MultipartFile file
    ) {

        long startedAt = System.nanoTime();

        // Parse and validate the workbook before any writes.
        var parsed = parser.parse(file);

        var errors = new ArrayList<>(parsed.errors());

        long submittedRows = 0;
        long newlyAccepted = 0;
        long duplicateSubmissions = 0;

        for (var row : parsed.validRows()) {

            try {

                var event = new ProductEvent(
                        IngestionSource.EXCEL,
                        row.product(),
                        Instant.now(clock)
                );

                var result = submissionService.submit(event);

                submittedRows++;

                if (result.newlyAccepted()) {

                    newlyAccepted++;

                } else {

                    duplicateSubmissions++;
                }

            } catch (ConstraintViolationException exception) {

                errors.add(
                        new ExcelRowError(
                                row.rowNumber(),

                                row.product()
                                        .product()
                                        .productId(),

                                "INVALID_PRODUCT",

                                "Product validation failed"
                        )
                );
            }
        }

        errors.sort(
                Comparator.comparingInt(
                        ExcelRowError::rowNumber
                )
        );

        return new ExcelUploadSummary(

                file.getOriginalFilename() == null
                        ? "products.xlsx"
                        : file.getOriginalFilename(),

                parsed.totalRows(),

                submittedRows,

                errors.size(),

                newlyAccepted,

                duplicateSubmissions,

                errors,

                elapsedMillis(startedAt)
        );
    }

    private long elapsedMillis(long startedAt) {

        return TimeUnit.NANOSECONDS.toMillis(
                System.nanoTime() - startedAt
        );
    }
}
