package com.cdms.core.change.locking;

import java.sql.SQLException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers
@SpringBootTest(properties = {
        "cdms.polling.enabled=false",
        "cdms.inbox.worker.enabled=false"
})
class PostgresProductLockIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres =
            new PostgreSQLContainer<>("postgres:17");

    @Autowired
    private ProductLock productLock;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private JdbcClient jdbcClient;

    private TransactionTemplate transaction() {

        return new TransactionTemplate(
                transactionManager
        );
    }

    @Test
    void shouldAcquireLockInsideTransaction() {

        transaction().executeWithoutResult(status -> {

            productLock.acquire(1);

            Long count = jdbcClient.sql("""
                    SELECT COUNT(*)
                    FROM pg_locks
                    WHERE locktype = 'advisory'
                      AND pid = pg_backend_pid()
                      AND granted = true
                    """)
                    .query(Long.class)
                    .single();

            assertEquals(1L, count);
        });
    }

    @Test
    void shouldReleaseLockAfterCommit() {

        transaction().executeWithoutResult(status ->
                productLock.acquire(1)
        );

        assertEquals(0L, countGrantedAdvisoryLocks());

        transaction().executeWithoutResult(status ->
                productLock.acquire(1)
        );
    }

    @Test
    void shouldReleaseLockAfterRollback() {

        transaction().executeWithoutResult(status -> {

            productLock.acquire(1);

            status.setRollbackOnly();
        });

        assertEquals(0L, countGrantedAdvisoryLocks());

        transaction().executeWithoutResult(status ->
                productLock.acquire(1)
        );
    }

    @Test
    void shouldBlockConcurrentTransactionForSameProduct()
            throws Exception {

        var executor = Executors.newFixedThreadPool(2);

        var firstAcquired = new CountDownLatch(1);

        var releaseFirst = new CountDownLatch(1);

        var secondStarted = new CountDownLatch(1);

        try {

            var first = executor.submit(() ->
                    transaction().executeWithoutResult(status -> {

                        productLock.acquire(1);

                        firstAcquired.countDown();

                        await(releaseFirst);
                    })
            );

            await(firstAcquired);

            var second = executor.submit(() ->
                    transaction().executeWithoutResult(status -> {

                        secondStarted.countDown();

                        productLock.acquire(1);
                    })
            );

            await(secondStarted);

            assertThrows(
                    TimeoutException.class,
                    () -> second.get(
                            200,
                            TimeUnit.MILLISECONDS
                    )
            );

            releaseFirst.countDown();

            first.get(5, TimeUnit.SECONDS);

            second.get(5, TimeUnit.SECONDS);

        } finally {

            releaseFirst.countDown();

            executor.shutdownNow();
        }
    }

    @Test
    void shouldAllowConcurrentLocksForDifferentProducts()
            throws Exception {

        var executor = Executors.newFixedThreadPool(2);

        var firstAcquired = new CountDownLatch(1);

        var releaseFirst = new CountDownLatch(1);

        try {

            var first = executor.submit(() ->
                    transaction().executeWithoutResult(status -> {

                        productLock.acquire(1);

                        firstAcquired.countDown();

                        await(releaseFirst);
                    })
            );

            await(firstAcquired);

            var second = executor.submit(() ->
                    transaction().executeWithoutResult(status ->
                            productLock.acquire(2)
                    )
            );

            second.get(2, TimeUnit.SECONDS);

            assertFalse(first.isDone());

            releaseFirst.countDown();

            first.get(5, TimeUnit.SECONDS);

        } finally {

            releaseFirst.countDown();

            executor.shutdownNow();
        }
    }

    @Test
    void shouldFailWhenLockTimeoutIsExceeded()
            throws Exception {

        var executor = Executors.newSingleThreadExecutor();

        var firstAcquired = new CountDownLatch(1);

        var releaseFirst = new CountDownLatch(1);

        try {

            var first = executor.submit(() ->
                    transaction().executeWithoutResult(status -> {

                        productLock.acquire(1);

                        firstAcquired.countDown();

                        await(releaseFirst);
                    })
            );

            await(firstAcquired);

            DataAccessException exception = assertThrows(
                    DataAccessException.class,
                    () -> transaction().executeWithoutResult(status ->
                            productLock.acquire(1)
                    )
            );

            assertTrue(
                    containsSqlState(exception, "55P03"),
                    "Expected PostgreSQL lock timeout SQLSTATE 55P03"
            );

            releaseFirst.countDown();

            first.get(5, TimeUnit.SECONDS);

            transaction().executeWithoutResult(status ->
                    productLock.acquire(1)
            );

        } finally {

            releaseFirst.countDown();

            executor.shutdownNow();
        }
    }

    private long countGrantedAdvisoryLocks() {

        return jdbcClient.sql("""
                SELECT COUNT(*)
                FROM pg_locks
                WHERE locktype = 'advisory'
                  AND database = (
                      SELECT oid
                      FROM pg_database
                      WHERE datname = current_database()
                  )
                  AND granted = true
                """)
                .query(Long.class)
                .single();
    }

    private boolean containsSqlState(
            Throwable throwable,
            String expected
    ) {

        Throwable current = throwable;

        while (current != null) {

            if (current instanceof SQLException sqlException
                    && expected.equals(sqlException.getSQLState())) {

                return true;
            }

            current = current.getCause();
        }

        return false;
    }

    private void await(CountDownLatch latch) {

        try {

            if (!latch.await(10, TimeUnit.SECONDS)) {

                throw new IllegalStateException(
                        "Timed out waiting for test synchronization"
                );
            }

        } catch (InterruptedException exception) {

            Thread.currentThread().interrupt();

            throw new IllegalStateException(
                    "Test thread interrupted",
                    exception
            );
        }
    }
}