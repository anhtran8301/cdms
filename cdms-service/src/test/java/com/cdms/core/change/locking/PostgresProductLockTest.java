package com.cdms.core.change.locking;

import static org.junit.jupiter.api.Assertions.assertThrows;
import org.junit.jupiter.api.Test;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import org.springframework.jdbc.core.simple.JdbcClient;

class PostgresProductLockTest {

    private final JdbcClient jdbcClient =
            mock(JdbcClient.class);

    private final ProductLock lock =
            new PostgresProductLock(jdbcClient);

    @Test
    void shouldRejectInvalidProductId() {

        assertThrows(
                IllegalArgumentException.class,
                () -> lock.acquire(0)
        );

        verifyNoInteractions(jdbcClient);
    }

    @Test
    void shouldRejectNegativeProductId() {

        assertThrows(
                IllegalArgumentException.class,
                () -> lock.acquire(-1)
        );

        verifyNoInteractions(jdbcClient);
    }

    @Test
    void shouldRejectLockOutsideTransaction() {

        assertThrows(
                IllegalStateException.class,
                () -> lock.acquire(1)
        );

        verifyNoInteractions(jdbcClient);
    }
}