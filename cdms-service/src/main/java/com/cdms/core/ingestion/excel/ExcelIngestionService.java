package com.cdms.core.ingestion.excel;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import com.cdms.core.change.application.ProductProcessingService;
import com.cdms.core.change.domain.IngestionSource;
import com.cdms.core.change.domain.ProcessingResult;
import com.cdms.core.change.domain.ProductEvent;

import jakarta.validation.ConstraintViolationException;

@Service
public class ExcelIngestionService {

    private final ExcelProductParser parser;

    private final ProductProcessingService processingService;

    private final Clock clock;

    public ExcelIngestionService(
            ExcelProductParser parser,
            ProductProcessingService processingService,
            Clock clock
    ) {

        this.parser = parser;
        this.processingService = processingService;
        this.clock = clock;
    }

    public ExcelUploadSummary ingest(MultipartFile file) {

        long startedAt = System.nanoTime();

        // Step 1: Parse and validate workbook
        ExcelParseResult parsed = parser.parse(file);

        // Step 2: Preserve parser validation errors
        var errors = new ArrayList<>(parsed.errors());

        Map<ProcessingResult, Long> results =
                new EnumMap<>(ProcessingResult.class);

        long processedRows = 0;

        // Step 3: Process valid rows independently
        for (ExcelParsedRow row : parsed.validRows()) {

            try {

                ProductEvent event = new ProductEvent(
                        IngestionSource.EXCEL,
                        row.product(),
                        Instant.now(clock)
                );

                var outcome =
                        processingService.process(event);

                results.merge(
                        outcome.result(),
                        1L,
                        Long::sum
                );

                processedRows++;

            } catch (ConstraintViolationException exception) {

                errors.add(new ExcelRowError(
                        row.rowNumber(),
                        row.product().product().productId(),
                        "INVALID_PRODUCT",
                        "Product failed domain validation"
                ));
            }
        }

        // Step 4: Return errors in original row order
        errors.sort(
                Comparator.comparingInt(
                        ExcelRowError::rowNumber
                )
        );

        // Step 5: Build processing summary
        return new ExcelUploadSummary(
                file.getOriginalFilename(),
                parsed.totalRows(),
                processedRows,
                errors.size(),
                results,
                errors,
                elapsedMs(startedAt)
        );
    }

    private long elapsedMs(long startedAt) {

        return TimeUnit.NANOSECONDS.toMillis(
                System.nanoTime() - startedAt
        );
    }
}