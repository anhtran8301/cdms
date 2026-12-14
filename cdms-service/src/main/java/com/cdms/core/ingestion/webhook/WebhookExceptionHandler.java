package com.cdms.core.ingestion.webhook;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import jakarta.validation
        .ConstraintViolationException;

@RestControllerAdvice(
        assignableTypes = ProductWebhookController.class
)
public class WebhookExceptionHandler
        extends ResponseEntityExceptionHandler {

    private static final Logger log =
            LoggerFactory.getLogger(
                    WebhookExceptionHandler.class
            );

    @ExceptionHandler({
            IllegalArgumentException.class,
            ConstraintViolationException.class
    })
    public ProblemDetail handleInvalidRequest(
            RuntimeException exception
    ) {

        ProblemDetail problem =
                ProblemDetail.forStatusAndDetail(
                        HttpStatus.BAD_REQUEST,
                        "Invalid product event"
                );

        problem.setTitle("Invalid webhook request");

        return problem;
    }

    @ExceptionHandler({
            DataAccessResourceFailureException.class,
            CannotCreateTransactionException.class,
            CannotAcquireLockException.class,
            PessimisticLockingFailureException.class,
            QueryTimeoutException.class
    })
    public ProblemDetail handleTemporaryFailure(
            RuntimeException exception
    ) {

        log.warn(
                "Temporary webhook processing failure",
                exception
        );

        ProblemDetail problem =
                ProblemDetail.forStatusAndDetail(
                        HttpStatus.SERVICE_UNAVAILABLE,
                        "Product processing is temporarily unavailable"
                );

        problem.setTitle("Service unavailable");

        return problem;
    }

    @ExceptionHandler(Exception.class)
    public ProblemDetail handleUnexpectedFailure(
            Exception exception
    ) {

        log.error(
                "Unexpected webhook processing failure",
                exception
        );

        ProblemDetail problem =
                ProblemDetail.forStatusAndDetail(
                        HttpStatus.INTERNAL_SERVER_ERROR,
                        "An unexpected processing error occurred"
                );

        problem.setTitle("Internal server error");

        return problem;
    }
}