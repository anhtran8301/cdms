package com.cdms.core.change.locking;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support
        .TransactionSynchronizationManager;

@Component
public class PostgresProductLock implements ProductLock {

    private static final int LOCK_NAMESPACE = 1001;

    private final JdbcClient jdbcClient;

    public PostgresProductLock(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public void acquire(int productId) {

        if (productId <= 0) {

            throw new IllegalArgumentException(
                    "Product ID must be positive"
            );
        }

        if (!TransactionSynchronizationManager
                .isActualTransactionActive()) {

            throw new IllegalStateException(
                    "Product lock requires an active transaction"
            );
        }

        jdbcClient.sql("""
                SELECT set_config(
                    'lock_timeout',
                    '3000ms',
                    true
                )
                """)
                .query(String.class)
                .single();

        jdbcClient.sql("""
                SELECT pg_advisory_xact_lock(
                    :namespace,
                    :productId
                )
                """)
                .param("namespace", LOCK_NAMESPACE)
                .param("productId", productId)
                .query((rs, rowNum) -> Boolean.TRUE)
                .single();
    }
}