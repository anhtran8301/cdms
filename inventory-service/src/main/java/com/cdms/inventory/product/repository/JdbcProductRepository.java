package com.cdms.inventory.product.repository;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.cdms.inventory.product.domain.Product;
import com.cdms.inventory.product.domain.ProductDetails;
import com.cdms.inventory.product.query.ProductQuery;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

@Repository
public class JdbcProductRepository
        implements ProductRepository {

    private final JdbcClient jdbcClient;
    private final ObjectMapper objectMapper;
    private final ProductRowMapper rowMapper;

    public JdbcProductRepository(
            JdbcClient jdbcClient,
            ObjectMapper objectMapper,
            ProductRowMapper rowMapper
    ) {
        this.jdbcClient = jdbcClient;
        this.objectMapper = objectMapper;
        this.rowMapper = rowMapper;
    }

    @Override
    public Product insert(
            ProductDetails details,
            Instant now
    ) {

        String sql = """
                INSERT INTO products (
                    sku,
                    partner_sku,
                    payload,
                    source_version,
                    created_at,
                    updated_at
                )
                VALUES (
                    :sku,
                    :partnerSku,
                    CAST(:payload AS jsonb),
                    1,
                    :createdAt,
                    :updatedAt
                )
                RETURNING *
                """;

        return jdbcClient.sql(sql)
                .param("sku", details.sku())
                .param("partnerSku", details.partnerSKU())
                .param("payload", serialize(details))
                .param("createdAt", now.atOffset(ZoneOffset.UTC))
                .param("updatedAt", now.atOffset(ZoneOffset.UTC))
                .query(rowMapper)
                .single();
    }

    @Override
    public Optional<Product> findById(int productId) {

        String sql = """
                SELECT *
                FROM products
                WHERE product_id = :productId
                """;

        return jdbcClient.sql(sql)
                .param("productId", productId)
                .query(rowMapper)
                .optional();
    }

    @Override
    public Optional<Product> findByIdForUpdate(
            int productId
    ) {

        String sql = """
                SELECT *
                FROM products
                WHERE product_id = :productId
                FOR UPDATE
                """;

        return jdbcClient.sql(sql)
                .param("productId", productId)
                .query(rowMapper)
                .optional();
    }

    @Override
    public Optional<Product> findByPartnerSku(
            String partnerSku
    ) {

        String sql = """
                SELECT *
                FROM products
                WHERE partner_sku = :partnerSku
                ORDER BY product_id
                LIMIT 1
                """;

        return jdbcClient.sql(sql)
                .param("partnerSku", partnerSku)
                .query(rowMapper)
                .optional();
    }

    @Override
    public List<Product> findAll(
            int pageIndex,
            int pageSize
    ) {

        if (pageIndex < 0 || pageSize <= 0) {
            throw new IllegalArgumentException(
                    "Invalid pagination parameters"
            );
        }

        long offset = (long) pageIndex * pageSize;

        String sql = """
                SELECT *
                FROM products
                ORDER BY product_id
                LIMIT :pageSize
                OFFSET :offset
                """;

        return jdbcClient.sql(sql)
                .param("pageSize", pageSize)
                .param("offset", offset)
                .query(rowMapper)
                .list();
    }

    @Override
    public Product update(Product product) {

        String sql = """
                UPDATE products
                SET
                    sku = :sku,
                    partner_sku = :partnerSku,
                    payload = CAST(:payload AS jsonb),
                    source_version = :sourceVersion,
                    updated_at = :updatedAt
                WHERE product_id = :productId
                RETURNING *
                """;

        return jdbcClient.sql(sql)
                .param("sku", product.details().sku())
                .param(
                        "partnerSku",
                        product.details().partnerSKU()
                )
                .param(
                        "payload",
                        serialize(product.details())
                )
                .param(
                        "sourceVersion",
                        product.sourceVersion()
                )
                .param(
                        "updatedAt",
                        product.updatedAt()
                                .atOffset(ZoneOffset.UTC)
                )
                .param(
                        "productId",
                        product.productId()
                )
                .query(rowMapper)
                .single();
    }

    @Override
    public long count() {

        return jdbcClient.sql("""
                        SELECT COUNT(*)
                        FROM products
                        """)
                .query(Long.class)
                .single();
    }

    private String serialize(ProductDetails details) {

        try {
            return objectMapper.writeValueAsString(
                    details
            );
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(
                    "Failed to serialize product details",
                    e
            );
        }
    }

@Override
        public List<Product> search(ProductQuery query) {

        StringBuilder sql = new StringBuilder("""
                SELECT *
                FROM products
                WHERE 1 = 1
                """);

        Map<String, Object> params = new HashMap<>();

        if (query.keyword() != null
                && !query.keyword().isBlank()) {

                sql.append("""
                        AND (
                        sku ILIKE :keyword
                        OR partner_sku ILIKE :keyword
                        OR payload ->> 'productName'
                                ILIKE :keyword
                        )
                        """);

                params.put(
                        "keyword",
                        "%" + query.keyword() + "%"
                );
        }

        if (!query.skus().isEmpty()) {

                sql.append("""
                        AND sku IN (:skus)
                        """);

                params.put("skus", query.skus());
        }

        if (!query.partnerSkus().isEmpty()) {

                sql.append("""
                        AND partner_sku IN (:partnerSkus)
                        """);

                params.put(
                        "partnerSkus",
                        query.partnerSkus()
                );
        }

        sql.append("""
                ORDER BY product_id
                LIMIT :pageSize
                OFFSET :offset
                """);

        params.put("pageSize", query.pageSize());
        params.put("offset", query.offset());

        return jdbcClient.sql(sql.toString())
                .params(params)
                .query(rowMapper)
                .list();
        }
}