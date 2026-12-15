package com.cdms.core.inbox.application;

import java.util.Objects;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.cdms.core.change.domain.ProductEvent;
import com.cdms.core.change.hashing.ProductContentHasher;
import com.cdms.core.inbox.domain.InboxSubmission;
import com.cdms.core.inbox.domain.InboxSubmissionResult;
import com.cdms.core.inbox.persistence.InboxRepository;

import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validator;

@Service
public class InboxSubmissionService {

    private final InboxRepository inboxRepository;

    private final ProductContentHasher contentHasher;

    private final Validator validator;

    public InboxSubmissionService(
            InboxRepository inboxRepository,
            ProductContentHasher contentHasher,
            Validator validator
    ) {

        this.inboxRepository = inboxRepository;
        this.contentHasher = contentHasher;
        this.validator = validator;
    }

    @Transactional(
            isolation = Isolation.READ_COMMITTED
    )
    public InboxSubmissionResult submit(
            ProductEvent event
    ) {

        Objects.requireNonNull(event);

        var violations = validator.validate(
                event.data()
        );

        if (!violations.isEmpty()) {

            throw new ConstraintViolationException(
                    violations
            );
        }

        String contentHash = contentHasher.hash(
                event.data().product()
        );

        var submission = new InboxSubmission(
                event,
                contentHash
        );

        return inboxRepository.submit(submission);
    }
}