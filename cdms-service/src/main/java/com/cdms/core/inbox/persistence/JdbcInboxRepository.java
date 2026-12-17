package com.cdms.core.inbox.persistence;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import org.springframework.dao.DataRetrievalFailureException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.cdms.contract.product.ProductDto;
import com.cdms.core.change.domain.ProcessingResult;
import com.cdms.core.inbox.domain.InboxEvent;
import com.cdms.core.inbox.domain.InboxStatus;
import com.cdms.core.inbox.domain.InboxSubmission;
import com.cdms.core.inbox.domain.InboxSubmissionResult;
import com.cdms.core.inbox.management.InboxEventQuery;
import com.cdms.core.inbox.management.InboxReplayResult;
import com.cdms.core.inbox.retry.RetryDecision;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

@Repository
public class JdbcInboxRepository
        implements InboxRepository {

    private final JdbcClient jdbcClient;

    private final ObjectMapper objectMapper;

    private final InboxEventRowMapper rowMapper;

    public JdbcInboxRepository(
            JdbcClient jdbcClient,
            ObjectMapper objectMapper,
            InboxEventRowMapper rowMapper
    ) {

        this.jdbcClient = jdbcClient;
        this.objectMapper = objectMapper;
        this.rowMapper = rowMapper;
    }

    @Override
    public InboxSubmissionResult submit(
            InboxSubmission submission
    ) {

        Objects.requireNonNull(submission);

        var event = submission.event();

        Optional<InboxSubmissionResult> inserted =
                jdbcClient.sql("""
                        INSERT INTO product_event_inbox (
                            product_id,
                            source_version,
                            ingestion_source,
                            content_hash,
                            payload,
                            source_updated_at,
                            received_at
                        )
                        VALUES (
                            :productId,
                            :sourceVersion,
                            :ingestionSource,
                            :contentHash,
                            CAST(:payload AS JSONB),
                            :sourceUpdatedAt,
                            :receivedAt
                        )
                        ON CONFLICT (
                            product_id,
                            source_version,
                            content_hash
                        )
                        DO NOTHING
                        RETURNING id, status
                        """)
                        .param(
                                "productId",
                                submission.productId()
                        )
                        .param(
                                "sourceVersion",
                                submission.sourceVersion()
                        )
                        .param(
                                "ingestionSource",
                                event.source().name()
                        )
                        .param(
                                "contentHash",
                                submission.contentHash()
                        )
                        .param(
                                "payload",
                                serialize(event.data().product())
                        )
                        .param(
                                "sourceUpdatedAt",
                                event.data()
                                        .sourceUpdatedAt()
                                        .atOffset(ZoneOffset.UTC)
                        )
                        .param(
                                "receivedAt",
                                event.receivedAt()
                                        .atOffset(ZoneOffset.UTC)
                        )
                        .query((rs, rowNum) ->
                                new InboxSubmissionResult(
                                        rs.getLong("id"),
                                        true,
                                        InboxStatus.valueOf(
                                                rs.getString("status")
                                        )
                                )
                        )
                        .optional();

        if (inserted.isPresent()) {
            return inserted.get();
        }

        // Separate SQL statement:
        // READ_COMMITTED can observe the winning insert.
        return findExistingSubmission(submission);
    }

    private InboxSubmissionResult findExistingSubmission(
            InboxSubmission submission
    ) {

        return jdbcClient.sql("""
                SELECT id, status
                FROM product_event_inbox
                WHERE product_id = :productId
                  AND source_version = :sourceVersion
                  AND content_hash = :contentHash
                """)
                .param(
                        "productId",
                        submission.productId()
                )
                .param(
                        "sourceVersion",
                        submission.sourceVersion()
                )
                .param(
                        "contentHash",
                        submission.contentHash()
                )
                .query((rs, rowNum) ->
                        new InboxSubmissionResult(
                                rs.getLong("id"),
                                false,
                                InboxStatus.valueOf(
                                        rs.getString("status")
                                )
                        )
                )
                .optional()
                .orElseThrow(() ->
                        new DataRetrievalFailureException(
                                "Conflicting inbox record not found"
                        )
                );
    }

    @Override
    public Optional<InboxEvent> findById(
            long inboxId
    ) {

        if (inboxId <= 0) {
            throw new IllegalArgumentException(
                    "Inbox ID must be positive"
            );
        }

        return jdbcClient.sql("""
                SELECT *
                FROM product_event_inbox
                WHERE id = :id
                """)
                .param("id", inboxId)
                .query(rowMapper)
                .optional();
    }

    @Override
    public Optional<InboxEvent> findByIdentity(
            int productId,
            long sourceVersion,
            String contentHash
    ) {

        return jdbcClient.sql("""
                SELECT *
                FROM product_event_inbox
                WHERE product_id = :productId
                  AND source_version = :sourceVersion
                  AND content_hash = :contentHash
                """)
                .param("productId", productId)
                .param("sourceVersion", sourceVersion)
                .param("contentHash", contentHash)
                .query(rowMapper)
                .optional();
    }

    @Override
    public long count() {

        return jdbcClient.sql("""
                SELECT COUNT(*)
                FROM product_event_inbox
                """)
                .query(Long.class)
                .single();
    }

    private String serialize(ProductDto product) {

        try {

            return objectMapper.writeValueAsString(
                    product
            );

        } catch (JsonProcessingException exception) {

            throw new IllegalStateException(
                    "Unable to serialize inbox payload",
                    exception
            );
        }
    }

    @Override
    public Optional<InboxEvent> claimNext() {

        requireActiveTransaction();

        return jdbcClient.sql("""
                SELECT *
                FROM product_event_inbox
                WHERE status IN ('PENDING', 'RETRY')
                AND next_retry_at <= NOW()
                ORDER BY next_retry_at ASC, id ASC
                LIMIT 1
                FOR UPDATE SKIP LOCKED
                """)
                .query(rowMapper)
                .optional();
    }

    @Override
    public void markProcessing(long inboxId) {

        requireActiveTransaction();

        int updated = jdbcClient.sql("""
                UPDATE product_event_inbox
                SET status = 'PROCESSING'
                WHERE id = :id
                AND status IN ('PENDING', 'RETRY')
                AND next_retry_at <= NOW()
                """)
                .param("id", inboxId)
                .update();

        requireSingleUpdatedRow(
                updated,
                inboxId,
                "mark PROCESSING"
        );
    }

    @Override
    public void markCompleted(
            long inboxId,
            ProcessingResult result,
            Instant processedAt
    ) {

        requireActiveTransaction();

        Objects.requireNonNull(result);
        Objects.requireNonNull(processedAt);

        int updated = jdbcClient.sql("""
                UPDATE product_event_inbox
                SET status = 'COMPLETED',
                    processing_result = :result,
                    processed_at = :processedAt,
                    last_error = NULL
                WHERE id = :id
                AND status = 'PROCESSING'
                """)
                .param("id", inboxId)
                .param("result", result.name())
                .param(
                        "processedAt",
                        processedAt.atOffset(ZoneOffset.UTC)
                )
                .update();

        requireSingleUpdatedRow(
                updated,
                inboxId,
                "mark COMPLETED"
        );
    }

    private void requireActiveTransaction() {

        if (!TransactionSynchronizationManager
                .isActualTransactionActive()) {

            throw new IllegalStateException(
                    "Inbox processing requires "
                            + "an active database transaction"
            );
        }
    }

    private void requireSingleUpdatedRow(
            int updated,
            long inboxId,
            String operation
    ) {

        if (updated != 1) {

            throw new DataRetrievalFailureException(
                    "Unable to " + operation
                            + " for inbox event "
                            + inboxId
                            + "; affected rows: "
                            + updated
            );
        }
    }

    @Override
public boolean recordFailure(
        long inboxId,
        int expectedAttemptCount,
        Instant expectedNextRetryAt,
        RetryDecision decision,
        Instant failedAt,
        String lastError
) {

    requireActiveTransaction();

    Objects.requireNonNull(expectedNextRetryAt);
    Objects.requireNonNull(decision);
    Objects.requireNonNull(failedAt);
    Objects.requireNonNull(lastError);

    if (decision.attemptCount()
            != Math.addExact(expectedAttemptCount, 1)) {

        throw new IllegalArgumentException(
                "Invalid attempt count transition"
        );
    }

    var nextRetryAt = failedAt.plus(decision.delay());

    int updated = jdbcClient.sql("""
            UPDATE product_event_inbox
            SET status = :status,
                attempt_count = :attemptCount,
                next_retry_at = GREATEST(
                    CAST(:nextRetryAt AS TIMESTAMPTZ),
                    next_retry_at + INTERVAL '1 microsecond'
                ),
                last_error = :lastError,
                processing_result = NULL,
                processed_at = CASE
                    WHEN :status = 'DEAD'
                    THEN CAST(:failedAt AS TIMESTAMPTZ)
                    ELSE NULL
                END
            WHERE id = :id
              AND status IN ('PENDING', 'RETRY')
              AND attempt_count = :expectedAttemptCount
              AND next_retry_at = :expectedNextRetryAt
            """)
            .param("id", inboxId)
            .param("status", decision.status().name())
            .param("attemptCount", decision.attemptCount())
            .param(
                    "nextRetryAt",
                    nextRetryAt.atOffset(ZoneOffset.UTC)
            )
            .param(
                    "failedAt",
                    failedAt.atOffset(ZoneOffset.UTC)
            )
            .param("lastError", lastError)
            .param(
                    "expectedAttemptCount",
                    expectedAttemptCount
            )
            .param(
                    "expectedNextRetryAt",
                    expectedNextRetryAt.atOffset(
                            ZoneOffset.UTC
                    )
            )
            .update();

    return updated == 1;
}

        @Override
public List<InboxEvent> findEvents(
        InboxEventQuery query
) {

    Objects.requireNonNull(query);

    StringBuilder sql = new StringBuilder("""
            SELECT *
            FROM product_event_inbox
            WHERE 1 = 1
            """);

    Map<String, Object> params = new HashMap<>();

    if (query.status() != null) {

        sql.append("""
                AND status = :status
                """);

        params.put(
                "status",
                query.status().name()
        );
    }

    if (query.productId() != null) {

        sql.append("""
                AND product_id = :productId
                """);

        params.put(
                "productId",
                query.productId()
        );
    }

    sql.append("""
            ORDER BY id DESC
            LIMIT :limit
            OFFSET :offset
            """);

    params.put(
            "limit",
            query.page().fetchLimit()
    );

    params.put(
            "offset",
            query.page().offset()
    );

    return jdbcClient.sql(sql.toString())
            .params(params)
            .query(rowMapper)
            .list();
}

@Override
public Optional<InboxReplayResult> replayDead(
        long inboxId
) {

    requireActiveTransaction();

    if (inboxId <= 0) {

        throw new IllegalArgumentException(
                "Inbox ID must be positive"
        );
    }

    return jdbcClient.sql("""
            UPDATE product_event_inbox
            SET status = 'PENDING',
                attempt_count = 0,
                next_retry_at = GREATEST(
                    clock_timestamp(),
                    next_retry_at + INTERVAL '1 microsecond'
                ),
                last_error = NULL,
                processing_result = NULL,
                processed_at = NULL
            WHERE id = :id
              AND status = 'DEAD'
            RETURNING
                id,
                status,
                attempt_count,
                next_retry_at
            """)
            .param("id", inboxId)
            .query((rs, rowNum) ->
                    new InboxReplayResult(
                            rs.getLong("id"),

                            InboxStatus.valueOf(
                                    rs.getString("status")
                            ),

                            rs.getInt("attempt_count"),

                            rs.getObject(
                                    "next_retry_at",
                                    java.time.OffsetDateTime.class
                            ).toInstant()
                    )
            )
            .optional();
}
}