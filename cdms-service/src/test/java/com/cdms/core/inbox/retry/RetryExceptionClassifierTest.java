package com.cdms.core.inbox.retry;

import java.sql.SQLException;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Test;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.transaction.CannotCreateTransactionException;

class RetryExceptionClassifierTest {

    private final RetryExceptionClassifier classifier =
            new RetryExceptionClassifier();

    @Test
    void shouldRetryDatabaseConnectionFailure() {

        assertTrue(classifier.isRetryable(
                new DataAccessResourceFailureException("DB down")
        ));
    }

    @Test
    void shouldRetryLockFailure() {

        assertTrue(classifier.isRetryable(
                new CannotAcquireLockException("Lock timeout")
        ));
    }

    @Test
    void shouldRetryQueryTimeout() {

        assertTrue(classifier.isRetryable(
                new QueryTimeoutException("Query timeout")
        ));
    }

    @Test
    void shouldRetryTransactionCreationFailure() {

        assertTrue(classifier.isRetryable(
                new CannotCreateTransactionException("DB down")
        ));
    }

    @Test
    void shouldRetryWrappedDeadlock() {

        assertTrue(classifier.isRetryable(
                new RuntimeException(
                        new SQLException("Deadlock", "40P01")
                )
        ));
    }

    @Test
    void shouldRetryWrappedSerializationFailure() {

        assertTrue(classifier.isRetryable(
                new RuntimeException(
                        new SQLException(
                                "Serialization failure",
                                "40001"
                        )
                )
        ));
    }

    @Test
    void shouldNotRetryConstraintViolation() {

        assertFalse(classifier.isRetryable(
                new DataIntegrityViolationException(
                        "Constraint violation"
                )
        ));
    }

    @Test
    void shouldNotRetryInvalidArgument() {

        assertFalse(classifier.isRetryable(
                new IllegalArgumentException("Invalid product")
        ));
    }

    @Test
    void shouldNotRetryUnknownProgrammingError() {

        assertFalse(classifier.isRetryable(
                new NullPointerException("Unexpected null")
        ));
    }
}