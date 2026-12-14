package com.cdms.core.change.query;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.cdms.core.change.domain.ProductChange;
import com.cdms.core.change.domain.ProductSnapshot;
import com.cdms.core.change.persistence.ProductChangeRowMapper;
import com.cdms.core.change.persistence.ProductSnapshotRowMapper;

@Repository
public class JdbcProductQueryRepository
        implements ProductQueryRepository {

    private final JdbcClient jdbcClient;

    private final ProductSnapshotRowMapper snapshotRowMapper;

    private final ProductChangeRowMapper changeRowMapper;

    public JdbcProductQueryRepository(
            JdbcClient jdbcClient,
            ProductSnapshotRowMapper snapshotRowMapper,
            ProductChangeRowMapper changeRowMapper
    ) {

        this.jdbcClient = jdbcClient;
        this.snapshotRowMapper = snapshotRowMapper;
        this.changeRowMapper = changeRowMapper;
    }

    @Override
    public List<ProductSnapshot> findSnapshots(
            PageQuery query
    ) {

        return jdbcClient.sql("""
                SELECT *
                FROM product_snapshots
                ORDER BY product_id ASC
                LIMIT :limit
                OFFSET :offset
                """)
                .param("limit", query.fetchLimit())
                .param("offset", query.offset())
                .query(snapshotRowMapper)
                .list();
    }

    @Override
    public List<ProductChange> findChanges(
            ChangeHistoryQuery query
    ) {

        StringBuilder sql = new StringBuilder("""
                SELECT *
                FROM product_changes
                WHERE 1 = 1
                """);

        Map<String, Object> params = new HashMap<>();

        if (query.productId() != null) {

            sql.append("""
                    AND product_id = :productId
                    """);

            params.put(
                    "productId",
                    query.productId()
            );
        }

        if (query.changeType() != null) {

            sql.append("""
                    AND change_type = :changeType
                    """);

            params.put(
                    "changeType",
                    query.changeType().name()
            );
        }

        if (query.ingestionSource() != null) {

            sql.append("""
                    AND ingestion_source = :ingestionSource
                    """);

            params.put(
                    "ingestionSource",
                    query.ingestionSource().name()
            );
        }

        if (query.productId() != null) {

            sql.append("""
                    ORDER BY source_version DESC
                    """);

        } else {

            sql.append("""
                    ORDER BY id DESC
                    """);
        }

        sql.append("""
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
                .query(changeRowMapper)
                .list();
    }
}