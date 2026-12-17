package com.cdms.core.inbox.retry;

import java.sql.SQLException;
import java.util.Collections;
import java.util.IdentityHashMap;

import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.CannotCreateTransactionException;

@Component
public class RetryExceptionClassifier {

    public boolean isRetryable(Throwable failure) {

        var visited = Collections.newSetFromMap(
                new IdentityHashMap<Throwable, Boolean>()
        );

        Throwable current = failure;

        while (current != null && visited.add(current)) {

            if (current instanceof TransientDataAccessException
                    || current instanceof DataAccessResourceFailureException
                    || current instanceof CannotCreateTransactionException) {

                return true;
            }

            if (current instanceof SQLException sqlException) {

                String state = sqlException.getSQLState();

                if (state != null && (
                        state.startsWith("08")
                                || state.equals("40001")
                                || state.equals("40P01")
                                || state.equals("55P03")
                                || state.equals("57P01")
                )) {

                    return true;
                }
            }

            current = current.getCause();
        }

        return false;
    }
}