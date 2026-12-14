package com.cdms.core.change.application;

import com.cdms.core.change.domain.ProductEvent;
import com.cdms.core.change.domain.ProcessingOutcome;
import com.cdms.core.change.hashing.ProductContentHasher;

import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validator;

import org.springframework.stereotype.Service;

import java.util.Objects;

@Service
public class ProductProcessingService {

    private final ProductContentHasher contentHasher;

    private final TransactionalProductProcessor processor;

    private final Validator validator;

    public ProductProcessingService(
            ProductContentHasher contentHasher,
            TransactionalProductProcessor processor,
            Validator validator
    ) {

        this.contentHasher = contentHasher;
        this.processor = processor;
        this.validator = validator;
    }

    public ProcessingOutcome process(ProductEvent event) {

        Objects.requireNonNull(
                event,
                "Product event must not be null"
        );

        validate(event);

        String incomingHash = contentHasher.hash(
                event.data().product()
        );

        return processor.process(
                event,
                incomingHash
        );
    }

    private void validate(ProductEvent event) {

        var violations = validator.validate(
                event.data()
        );

        if (!violations.isEmpty()) {

            throw new ConstraintViolationException(
                    violations
            );
        }
    }
}