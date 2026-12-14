package com.cdms.core.change.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Component;

import com.cdms.contract.product.ProductDto;
import com.cdms.core.change.domain.ProductSnapshot;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

@Component
public class ProductSnapshotRowMapper
        implements RowMapper<ProductSnapshot> {

    private final ObjectMapper objectMapper;

    public ProductSnapshotRowMapper(
            ObjectMapper objectMapper
    ) {
        this.objectMapper = objectMapper;
    }

    @Override
    public ProductSnapshot mapRow(
            ResultSet rs,
            int rowNum
    ) throws SQLException {

        try {

            ProductDto product = objectMapper.readValue(
                    rs.getString("payload"),
                    ProductDto.class
            );

            return new ProductSnapshot(
                    rs.getInt("product_id"),
                    rs.getLong("source_version"),
                    rs.getString("content_hash"),
                    product,
                    rs.getObject(
                            "source_updated_at",
                            OffsetDateTime.class
                    ).toInstant(),
                    rs.getObject(
                            "created_at",
                            OffsetDateTime.class
                    ).toInstant(),
                    rs.getObject(
                            "last_processed_at",
                            OffsetDateTime.class
                    ).toInstant()
            );

        } catch (JsonProcessingException exception) {

            throw new SQLException(
                    "Failed to deserialize product snapshot",
                    exception
            );
        }
    }
}