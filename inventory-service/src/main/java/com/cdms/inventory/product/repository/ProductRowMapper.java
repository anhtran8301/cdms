package com.cdms.inventory.product.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Component;

import com.cdms.inventory.product.domain.Product;
import com.cdms.inventory.product.domain.ProductDetails;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

@Component
public class ProductRowMapper implements RowMapper<Product> {

    private final ObjectMapper objectMapper;

    public ProductRowMapper(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public Product mapRow(ResultSet rs, int rowNum)
            throws SQLException {

        ProductDetails details = deserialize(
                rs.getString("payload")
        );

        return new Product(
                rs.getInt("product_id"),

                rs.getLong("source_version"),

                details,

                rs.getObject(
                        "created_at",
                        OffsetDateTime.class
                ).toInstant(),

                rs.getObject(
                        "updated_at",
                        OffsetDateTime.class
                ).toInstant()
        );
    }

    private ProductDetails deserialize(String payload)
            throws SQLException {

        try {
            return objectMapper.readValue(
                    payload,
                    ProductDetails.class
            );
        } catch (JsonProcessingException e) {
            throw new SQLException(
                    "Failed to deserialize product payload",
                    e
            );
        }
    }
}