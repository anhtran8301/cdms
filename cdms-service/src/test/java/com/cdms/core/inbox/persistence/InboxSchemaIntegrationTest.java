package com.cdms.core.inbox.persistence;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest(properties = {
        "cdms.polling.enabled=false",
        "cdms.inbox.worker.enabled=false"
})
@Testcontainers
@Transactional
class InboxSchemaIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres =
            new PostgreSQLContainer<>("postgres:17");

    private static final String HASH_A =
            "a".repeat(64);

    private static final String HASH_B =
            "b".repeat(64);

    @Autowired
    private JdbcClient jdbcClient;

    @Test
    void shouldCreatePendingInboxRecord() {

        insert(
                1,
                1,
                HASH_A,
                "WEBHOOK"
        );

        String status = jdbcClient.sql("""
                SELECT status
                FROM product_event_inbox
                WHERE product_id = 1
                """)
                .query(String.class)
                .single();

        assertEquals("PENDING", status);

        Integer attemptCount = jdbcClient.sql("""
                SELECT attempt_count
                FROM product_event_inbox
                WHERE product_id = 1
                """)
                .query(Integer.class)
                .single();

        assertEquals(0, attemptCount);
    }

    @Test
    void shouldRejectDuplicateAcrossSources() {

        insert(
                1,
                1,
                HASH_A,
                "WEBHOOK"
        );

        assertThrows(
                DataIntegrityViolationException.class,
                () -> insert(
                        1,
                        1,
                        HASH_A,
                        "SCHEDULER"
                )
        );
    }

    @Test
    void shouldAllowSameVersionWithDifferentHash() {

        insert(1, 1, HASH_A, "WEBHOOK");
        insert(1, 1, HASH_B, "EXCEL");

        assertEquals(2L, count());
    }

    @Test
    void shouldAllowSameHashWithDifferentVersion() {

        insert(1, 1, HASH_A, "WEBHOOK");
        insert(1, 2, HASH_A, "SCHEDULER");

        assertEquals(2L, count());
    }

    @Test
    void shouldAllowSameVersionForDifferentProducts() {

        insert(1, 1, HASH_A, "WEBHOOK");
        insert(2, 1, HASH_A, "WEBHOOK");

        assertEquals(2L, count());
    }

    @Test
    void shouldRejectInvalidSourceVersion() {

        assertThrows(
                DataIntegrityViolationException.class,
                () -> insert(
                        1,
                        0,
                        HASH_A,
                        "WEBHOOK"
                )
        );
    }

    @Test
    void shouldRejectInvalidContentHash() {

        assertThrows(
                DataIntegrityViolationException.class,
                () -> insert(
                        1,
                        1,
                        "invalid",
                        "WEBHOOK"
                )
        );
    }

    @Test
    void shouldRejectInvalidIngestionSource() {

        assertThrows(
                DataIntegrityViolationException.class,
                () -> insert(
                        1,
                        1,
                        HASH_A,
                        "UNKNOWN"
                )
        );
    }

    @Test
    void shouldRejectCompletedWithoutProcessingResult() {

        insert(1, 1, HASH_A, "WEBHOOK");

        assertThrows(
                DataIntegrityViolationException.class,
                () -> jdbcClient.sql("""
                        UPDATE product_event_inbox
                        SET status = 'COMPLETED',
                            processed_at = NOW()
                        WHERE product_id = 1
                        """).update()
        );
    }

    @Test
    void shouldAllowCompletedWithBusinessOutcome() {

        insert(1, 1, HASH_A, "WEBHOOK");

        int updated = jdbcClient.sql("""
                UPDATE product_event_inbox
                SET status = 'COMPLETED',
                    processing_result = 'STALE',
                    processed_at = NOW()
                WHERE product_id = 1
                """).update();

        assertEquals(1, updated);
    }

    @Test
    void shouldRejectNegativeAttemptCount() {

        insert(1, 1, HASH_A, "WEBHOOK");

        assertThrows(
                DataIntegrityViolationException.class,
                () -> jdbcClient.sql("""
                        UPDATE product_event_inbox
                        SET attempt_count = -1
                        WHERE product_id = 1
                        """).update()
        );
    }

    @Test
    void shouldCreateClaimablePartialIndex() {

        String indexDefinition = jdbcClient.sql("""
                SELECT indexdef
                FROM pg_indexes
                WHERE schemaname = current_schema()
                  AND tablename = 'product_event_inbox'
                  AND indexname = 'idx_inbox_claimable'
                """)
                .query(String.class)
                .single();

        assertTrue(indexDefinition.contains("next_retry_at"));
        assertTrue(indexDefinition.contains("WHERE"));
        assertTrue(indexDefinition.contains("PENDING"));
        assertTrue(indexDefinition.contains("RETRY"));
    }

    private void insert(
            int productId,
            long version,
            String hash,
            String source
    ) {

        jdbcClient.sql("""
                INSERT INTO product_event_inbox (
                    product_id,
                    source_version,
                    ingestion_source,
                    content_hash,
                    payload,
                    source_updated_at
                )
                VALUES (
                    :productId,
                    :sourceVersion,
                    :source,
                    :hash,
                    CAST(:payload AS JSONB),
                    NOW()
                )
                """)
                .param("productId", productId)
                .param("sourceVersion", version)
                .param("source", source)
                .param("hash", hash)
                .param(
                        "payload",
                        "{\"productId\":" + productId + "}"
                )
                .update();
    }

    private long count() {

        return jdbcClient.sql("""
                SELECT COUNT(*)
                FROM product_event_inbox
                """)
                .query(Long.class)
                .single();
    }
}