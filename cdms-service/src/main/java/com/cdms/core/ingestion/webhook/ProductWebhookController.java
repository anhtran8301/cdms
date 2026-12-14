package com.cdms.core.ingestion.webhook;

import java.time.Clock;
import java.time.Instant;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.cdms.contract.product.VersionedProductDto;
import com.cdms.core.change.application.ProductProcessingService;
import com.cdms.core.change.domain.IngestionSource;
import com.cdms.core.change.domain.ProcessingOutcome;
import com.cdms.core.change.domain.ProcessingResult;
import com.cdms.core.change.domain.ProductEvent;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/v1/ingestion/webhook/products")
public class ProductWebhookController {

    private final ProductProcessingService processingService;

    private final Clock clock;

    public ProductWebhookController(
            ProductProcessingService processingService,
            Clock clock
    ) {

        this.processingService = processingService;
        this.clock = clock;
    }

    @PostMapping
    public ResponseEntity<ProcessingOutcome> receive(
            @Valid @RequestBody VersionedProductDto request
    ) {

        ProductEvent event = new ProductEvent(
                IngestionSource.WEBHOOK,
                request,
                Instant.now(clock)
        );

        ProcessingOutcome outcome =
                processingService.process(event);

        if (outcome.result() == ProcessingResult.CONFLICT) {

            return ResponseEntity
                    .status(HttpStatus.CONFLICT)
                    .body(outcome);
        }

        return ResponseEntity.ok(outcome);
    }
}