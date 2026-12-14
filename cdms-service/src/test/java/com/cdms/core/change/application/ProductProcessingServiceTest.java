package com.cdms.core.change.application;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.AfterAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import org.junit.jupiter.api.Test;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.cdms.contract.product.ProductDto;
import com.cdms.contract.product.VersionedProductDto;
import com.cdms.core.change.domain.IngestionSource;
import com.cdms.core.change.domain.ProcessingOutcome;
import com.cdms.core.change.domain.ProcessingResult;
import com.cdms.core.change.domain.ProductEvent;
import com.cdms.core.change.hashing.ProductContentHasher;

import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;

class ProductProcessingServiceTest {

    private static final Instant NOW =
            Instant.parse("2026-12-13T10:00:00Z");

    private static final String HASH =
            "a".repeat(64);

    private static final ValidatorFactory VALIDATOR_FACTORY =
            Validation.buildDefaultValidatorFactory();

    private final ProductContentHasher hasher =
            mock(ProductContentHasher.class);

    private final TransactionalProductProcessor processor =
            mock(TransactionalProductProcessor.class);

    private final ProductProcessingService service =
            new ProductProcessingService(
                    hasher,
                    processor,
                    VALIDATOR_FACTORY.getValidator()
            );

    @AfterAll
    static void closeValidatorFactory() {
        VALIDATOR_FACTORY.close();
    }

    @Test
    void shouldHashProductAndDelegateProcessing() {

        ProductEvent event = createEvent(true);

        ProcessingOutcome expected =
                new ProcessingOutcome(
                        1,
                        6,
                        null,
                        6,
                        ProcessingResult.NEW
                );

        when(hasher.hash(event.data().product()))
                .thenReturn(HASH);

        when(processor.process(event, HASH))
                .thenReturn(expected);

        ProcessingOutcome actual =
                service.process(event);

        assertEquals(expected, actual);

        var ordered = inOrder(hasher, processor);

        ordered.verify(hasher)
                .hash(event.data().product());

        ordered.verify(processor)
                .process(event, HASH);
    }

    @Test
    void shouldRejectNullEvent() {

        assertThrows(
                NullPointerException.class,
                () -> service.process(null)
        );

        verifyNoInteractions(hasher, processor);
    }

    @Test
    void shouldRejectInvalidProductBeforeHashing() {

        ProductEvent event = createEvent(null);

        assertThrows(
                ConstraintViolationException.class,
                () -> service.process(event)
        );

        verifyNoInteractions(hasher, processor);
    }

    @Test
    void shouldNotInvokeProcessorWhenHashingFails() {

        ProductEvent event = createEvent(true);

        when(hasher.hash(event.data().product()))
                .thenThrow(
                        new IllegalStateException(
                                "Hashing failed"
                        )
                );

        assertThrows(
                IllegalStateException.class,
                () -> service.process(event)
        );

        verifyNoInteractions(processor);
    }

    private ProductEvent createEvent(Boolean isActive) {

        ProductDto product =
                new ProductDto(
                        1,
                        "PHONE001",
                        "PARTNER001",
                        "iPhone 15",
                        "Single",
                        true,
                        false,
                        "White",
                        null,
                        null,
                        isActive,
                        List.of("PCS"),
                        List.of()
                );

        return new ProductEvent(
                IngestionSource.WEBHOOK,
                new VersionedProductDto(
                        6L,
                        NOW,
                        product
                ),
                NOW
        );
    }
}