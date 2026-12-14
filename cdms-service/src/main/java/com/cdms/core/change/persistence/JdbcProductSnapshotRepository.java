package com.cdms.core.change.persistence;

import java.time.ZoneOffset;
import java.util.Optional;

import org.springframework.dao.DataRetrievalFailureException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.cdms.core.change.domain.ProductSnapshot;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

@Repository
public class JdbcProductSnapshotRepository
        implements ProductSnapshotRepository {

    private final JdbcClient jdbcClient;

    private final ObjectMapper objectMapper;

    private final ProductSnapshotRowMapper rowMapper;

    public JdbcProductSnapshotRepository(
            JdbcClient jdbcClient,
            ObjectMapper objectMapper,
            ProductSnapshotRowMapper rowMapper
    ) {

        this.jdbcClient = jdbcClient;
        this.objectMapper = objectMapper;
        this.rowMapper = rowMapper;
    }

    @Override
    public Optional<ProductSnapshot> findById(
            int productId
    ) {

        return jdbcClient.sql("""
                SELECT *
                FROM product_snapshots
                WHERE product_id = :productId
                """)
                .param("productId", productId)
                .query(rowMapper)
                .optional();
    }

    @Override
    public void insert(ProductSnapshot snapshot) {

        int affectedRows = jdbcClient.sql("""
                INSERT INTO product_snapshots (
                    product_id,
                    source_version,
                    content_hash,
                    payload,
                    source_updated_at,
                    created_at,
                    last_processed_at
                )
                VALUES (
                    :productId,
                    :sourceVersion,
                    :contentHash,
                    CAST(:payload AS jsonb),
                    :sourceUpdatedAt,
                    :createdAt,
                    :lastProcessedAt
                )
                """)
                .param("productId", snapshot.productId())
                .param("sourceVersion", snapshot.sourceVersion())
                .param("contentHash", snapshot.contentHash())
                .param("payload", serialize(snapshot))
                .param(
                        "sourceUpdatedAt",
                        snapshot.sourceUpdatedAt()
                                .atOffset(ZoneOffset.UTC)
                )
                .param(
                        "createdAt",
                        snapshot.createdAt()
                                .atOffset(ZoneOffset.UTC)
                )
                .param(
                        "lastProcessedAt",
                        snapshot.lastProcessedAt()
                                .atOffset(ZoneOffset.UTC)
                )
                .update();

        validateAffectedRows(affectedRows);
    }

    @Override
    public void update(ProductSnapshot snapshot) {

        int affectedRows = jdbcClient.sql("""
                UPDATE product_snapshots
                SET
                    source_version = :sourceVersion,
                    content_hash = :contentHash,
                    payload = CAST(:payload AS jsonb),
                    source_updated_at = :sourceUpdatedAt,
                    last_processed_at = :lastProcessedAt
                WHERE product_id = :productId
                  AND source_version < :sourceVersion
                """)
                .param("productId", snapshot.productId())
                .param("sourceVersion", snapshot.sourceVersion())
                .param("contentHash", snapshot.contentHash())
                .param("payload", serialize(snapshot))
                .param(
                        "sourceUpdatedAt",
                        snapshot.sourceUpdatedAt()
                                .atOffset(ZoneOffset.UTC)
                )
                .param(
                        "lastProcessedAt",
                        snapshot.lastProcessedAt()
                                .atOffset(ZoneOffset.UTC)
                )
                .update();

        validateAffectedRows(affectedRows);
    }

    @Override
    public long count() {

        return jdbcClient.sql("""
                SELECT COUNT(*)
                FROM product_snapshots
                """)
                .query(Long.class)
                .single();
    }

    private String serialize(ProductSnapshot snapshot) {

        try {

            return objectMapper.writeValueAsString(
                    snapshot.product()
            );

        } catch (JsonProcessingException exception) {

            throw new IllegalStateException(
                    "Failed to serialize product snapshot",
                    exception
            );
        }
    }

    private void validateAffectedRows(int affectedRows) {

        if (affectedRows != 1) {

            throw new DataRetrievalFailureException(
                    "Expected one affected snapshot row, got "
                            + affectedRows
            );
        }
    }
}