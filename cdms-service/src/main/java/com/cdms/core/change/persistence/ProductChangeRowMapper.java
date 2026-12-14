package com.cdms.core.change.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Component;

import com.cdms.contract.product.ProductDto;
import com.cdms.core.change.domain.ChangeType;
import com.cdms.core.change.domain.IngestionSource;
import com.cdms.core.change.domain.ProductChange;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

@Component
public class ProductChangeRowMapper
        implements RowMapper<ProductChange> {

    private final ObjectMapper objectMapper;

    public ProductChangeRowMapper(
            ObjectMapper objectMapper
    ) {
        this.objectMapper = objectMapper;
    }

    @Override
    public ProductChange mapRow(
            ResultSet rs,
            int rowNum
    ) throws SQLException {

        try {

            ProductDto product = objectMapper.readValue(
                    rs.getString("payload"),
                    ProductDto.class
            );

            return new ProductChange(
                    rs.getInt("product_id"),
                    rs.getLong("source_version"),
                    ChangeType.valueOf(
                            rs.getString("change_type")
                    ),
                    IngestionSource.valueOf(
                            rs.getString("ingestion_source")
                    ),
                    rs.getString("previous_hash"),
                    rs.getString("current_hash"),
                    product,
                    rs.getObject(
                            "source_updated_at",
                            OffsetDateTime.class
                    ).toInstant(),
                    rs.getObject(
                            "processed_at",
                            OffsetDateTime.class
                    ).toInstant()
            );

        } catch (JsonProcessingException exception) {

            throw new SQLException(
                    "Failed to deserialize product change",
                    exception
            );
        }
    }
}