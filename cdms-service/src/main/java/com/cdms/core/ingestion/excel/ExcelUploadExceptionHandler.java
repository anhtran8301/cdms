package com.cdms.core.ingestion.excel;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation
        .ResponseEntityExceptionHandler;

@RestControllerAdvice(
        assignableTypes = ExcelUploadController.class
)
public class ExcelUploadExceptionHandler
        extends ResponseEntityExceptionHandler {

    private static final Logger log =
            LoggerFactory.getLogger(
                    ExcelUploadExceptionHandler.class
            );

    @ExceptionHandler(ExcelValidationException.class)
    public ProblemDetail handleInvalidExcel(
            ExcelValidationException exception
    ) {

        ProblemDetail problem =
                ProblemDetail.forStatusAndDetail(
                        HttpStatus.BAD_REQUEST,
                        exception.getMessage()
                );

        problem.setTitle("Invalid Excel file");

        return problem;
    }

    @ExceptionHandler({
            DataAccessResourceFailureException.class,
            CannotCreateTransactionException.class,
            PessimisticLockingFailureException.class,
            QueryTimeoutException.class
    })
    public ProblemDetail handleTemporaryFailure(
            RuntimeException exception
    ) {

        log.warn(
                "Temporary Excel ingestion failure",
                exception
        );

        ProblemDetail problem =
                ProblemDetail.forStatusAndDetail(
                        HttpStatus.SERVICE_UNAVAILABLE,
                        "Excel submission temporarily unavailable. "
                                + "Some rows may already have been accepted. "
                                + "Reupload the same file to resume safely."
                );

        problem.setTitle("Service unavailable");

        return problem;
    }

    @ExceptionHandler(Exception.class)
    public ProblemDetail handleUnexpectedFailure(
            Exception exception
    ) {

        log.error(
                "Unexpected Excel ingestion failure",
                exception
        );

        ProblemDetail problem =
                ProblemDetail.forStatusAndDetail(
                        HttpStatus.INTERNAL_SERVER_ERROR,
                        "An unexpected Excel processing error occurred"
                );

        problem.setTitle("Internal server error");

        return problem;
    }
}