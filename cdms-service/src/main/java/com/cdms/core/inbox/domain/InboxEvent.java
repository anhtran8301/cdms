package com.cdms.core.inbox.domain;

import java.time.Instant;
import java.util.Objects;

import com.cdms.contract.product.ProductDto;
import com.cdms.contract.product.VersionedProductDto;
import com.cdms.core.change.domain.IngestionSource;
import com.cdms.core.change.domain.ProcessingResult;
import com.cdms.core.change.domain.ProductEvent;

public record InboxEvent(

        long id,

        int productId,

        long sourceVersion,

        IngestionSource ingestionSource,

        String contentHash,

        ProductDto product,

        Instant sourceUpdatedAt,

        InboxStatus status,

        ProcessingResult processingResult,

        int attemptCount,

        Instant nextRetryAt,

        String lastError,

        Instant receivedAt,

        Instant processedAt

) {

    public InboxEvent {

        Objects.requireNonNull(ingestionSource);
        Objects.requireNonNull(contentHash);
        Objects.requireNonNull(product);
        Objects.requireNonNull(sourceUpdatedAt);
        Objects.requireNonNull(status);
        Objects.requireNonNull(nextRetryAt);
        Objects.requireNonNull(receivedAt);

        if (id <= 0) {

            throw new IllegalArgumentException(
                    "Inbox ID must be positive"
            );
        }

        if (productId <= 0) {

            throw new IllegalArgumentException(
                    "Product ID must be positive"
            );
        }

        if (!Objects.equals(
                product.productId(),
                productId
        )) {

            throw new IllegalArgumentException(
                    "Product ID does not match payload"
            );
        }

        if (sourceVersion <= 0) {

            throw new IllegalArgumentException(
                    "Source version must be positive"
            );
        }

        if (!contentHash.matches(
                "^[0-9a-f]{64}$"
        )) {

            throw new IllegalArgumentException(
                    "Invalid SHA-256 content hash"
            );
        }

        if (attemptCount < 0) {

            throw new IllegalArgumentException(
                    "Attempt count must not be negative"
            );
        }

        validateCompletion(
                status,
                processingResult,
                processedAt
        );
    }

    public boolean isClaimableAt(Instant now) {

        Objects.requireNonNull(now);

        return status.isClaimable()
                && !nextRetryAt.isAfter(now);
    }

    public boolean isTerminal() {

        return status.isTerminal();
    }

    public ProductEvent toProductEvent() {

        return new ProductEvent(
                ingestionSource,
                new VersionedProductDto(
                        sourceVersion,
                        sourceUpdatedAt,
                        product
                ),
                receivedAt
        );
    }

    private static void validateCompletion(
            InboxStatus status,
            ProcessingResult result,
            Instant processedAt
    ) {

        if (status == InboxStatus.COMPLETED) {

            if (result == null || processedAt == null) {

                throw new IllegalArgumentException(
                        "Completed event requires result "
                                + "and processed timestamp"
                );
            }

            return;
        }

        if (status == InboxStatus.DEAD) {

            if (result != null || processedAt == null) {

                throw new IllegalArgumentException(
                        "Dead event requires a processed "
                                + "timestamp and no business result"
                );
            }

            return;
        }

        if (result != null || processedAt != null) {

            throw new IllegalArgumentException(
                    "Non-terminal event cannot have "
                            + "a processing result or processed timestamp"
            );
        }
    }
}