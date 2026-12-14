package com.cdms.core.change.query;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation
        .ResponseEntityExceptionHandler;

@RestControllerAdvice(
        assignableTypes = ProductQueryController.class
)
public class ProductQueryExceptionHandler
        extends ResponseEntityExceptionHandler {

    private static final Logger log =
            LoggerFactory.getLogger(
                    ProductQueryExceptionHandler.class
            );

    @ExceptionHandler(
            ProductSnapshotNotFoundException.class
    )
    public ProblemDetail handleNotFound(
            ProductSnapshotNotFoundException exception
    ) {

        ProblemDetail problem =
                ProblemDetail.forStatusAndDetail(
                        HttpStatus.NOT_FOUND,
                        exception.getMessage()
                );

        problem.setTitle("Product snapshot not found");

        return problem;
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ProblemDetail handleInvalidQuery(
            IllegalArgumentException exception
    ) {

        ProblemDetail problem =
                ProblemDetail.forStatusAndDetail(
                        HttpStatus.BAD_REQUEST,
                        exception.getMessage()
                );

        problem.setTitle("Invalid query parameters");

        return problem;
    }

    @ExceptionHandler({
            DataAccessResourceFailureException.class,
            CannotCreateTransactionException.class,
            QueryTimeoutException.class
    })
    public ProblemDetail handleTemporaryFailure(
            RuntimeException exception
    ) {

        log.warn("Product query failed", exception);

        return ProblemDetail.forStatusAndDetail(
                HttpStatus.SERVICE_UNAVAILABLE,
                "Product query is temporarily unavailable"
        );
    }

    @ExceptionHandler(Exception.class)
    public ProblemDetail handleUnexpectedFailure(
            Exception exception
    ) {

        log.error("Unexpected query failure", exception);

        return ProblemDetail.forStatusAndDetail(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "An unexpected query error occurred"
        );
    }
}