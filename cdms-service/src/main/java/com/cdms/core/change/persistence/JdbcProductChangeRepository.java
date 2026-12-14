package com.cdms.core.change.persistence;

import java.sql.Types;
import java.time.ZoneOffset;
import java.util.List;

import org.springframework.dao.DataRetrievalFailureException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.cdms.core.change.domain.ProductChange;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

@Repository
public class JdbcProductChangeRepository
        implements ProductChangeRepository {

    private final JdbcClient jdbcClient;

    private final ObjectMapper objectMapper;

    private final ProductChangeRowMapper rowMapper;

    public JdbcProductChangeRepository(
            JdbcClient jdbcClient,
            ObjectMapper objectMapper,
            ProductChangeRowMapper rowMapper
    ) {

        this.jdbcClient = jdbcClient;
        this.objectMapper = objectMapper;
        this.rowMapper = rowMapper;
    }

    @Override
    public void insert(ProductChange change) {

        int affectedRows = jdbcClient.sql("""
                INSERT INTO product_changes (
                    product_id,
                    source_version,
                    change_type,
                    ingestion_source,
                    previous_hash,
                    current_hash,
                    payload,
                    source_updated_at,
                    processed_at
                )
                VALUES (
                    :productId,
                    :sourceVersion,
                    :changeType,
                    :ingestionSource,
                    :previousHash,
                    :currentHash,
                    CAST(:payload AS jsonb),
                    :sourceUpdatedAt,
                    :processedAt
                )
                """)
                .param("productId", change.productId())
                .param("sourceVersion", change.sourceVersion())
                .param("changeType", change.changeType().name())
                .param(
                        "ingestionSource",
                        change.ingestionSource().name()
                )
                .param(
                        "previousHash",
                        change.previousHash(),
                        Types.VARCHAR
                )
                .param("currentHash", change.currentHash())
                .param("payload", serialize(change))
                .param(
                        "sourceUpdatedAt",
                        change.sourceUpdatedAt()
                                .atOffset(ZoneOffset.UTC)
                )
                .param(
                        "processedAt",
                        change.processedAt()
                                .atOffset(ZoneOffset.UTC)
                )
                .update();

        if (affectedRows != 1) {

            throw new DataRetrievalFailureException(
                    "Expected one inserted change row, got "
                            + affectedRows
            );
        }
    }

    @Override
    public List<ProductChange> findByProductId(
            int productId
    ) {

        return jdbcClient.sql("""
                SELECT *
                FROM product_changes
                WHERE product_id = :productId
                ORDER BY source_version ASC
                """)
                .param("productId", productId)
                .query(rowMapper)
                .list();
    }

    @Override
    public long countByProductId(int productId) {

        return jdbcClient.sql("""
                SELECT COUNT(*)
                FROM product_changes
                WHERE product_id = :productId
                """)
                .param("productId", productId)
                .query(Long.class)
                .single();
    }

    @Override
    public long count() {

        return jdbcClient.sql("""
                SELECT COUNT(*)
                FROM product_changes
                """)
                .query(Long.class)
                .single();
    }

    private String serialize(ProductChange change) {

        try {

            return objectMapper.writeValueAsString(
                    change.product()
            );

        } catch (JsonProcessingException exception) {

            throw new IllegalStateException(
                    "Failed to serialize product change",
                    exception
            );
        }
    }
}