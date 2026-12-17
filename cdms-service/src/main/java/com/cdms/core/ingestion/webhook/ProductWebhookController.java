package com.cdms.core.ingestion.webhook;

import java.time.Clock;
import java.time.Instant;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.cdms.contract.product.VersionedProductDto;
import com.cdms.core.change.domain.IngestionSource;
import com.cdms.core.change.domain.ProductEvent;
import com.cdms.core.inbox.application.InboxSubmissionService;
import com.cdms.core.inbox.domain.InboxSubmissionResult;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/v1/ingestion/webhook/products")
public class ProductWebhookController {

    private final InboxSubmissionService submissionService;

    private final Clock clock;

    public ProductWebhookController(
            InboxSubmissionService submissionService,
            Clock clock
    ) {

        this.submissionService = submissionService;
        this.clock = clock;
    }

    @PostMapping
    public ResponseEntity<InboxSubmissionResult> receive(

            @Valid
            @RequestBody
            VersionedProductDto request
    ) {

        var event = new ProductEvent(
                IngestionSource.WEBHOOK,
                request,
                Instant.now(clock)
        );

        var result = submissionService.submit(event);

        return ResponseEntity.accepted()
                .body(result);
    }
}