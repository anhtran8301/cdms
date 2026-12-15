package com.cdms.core.inbox.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Component;

import com.cdms.contract.product.ProductDto;
import com.cdms.core.change.domain.IngestionSource;
import com.cdms.core.change.domain.ProcessingResult;
import com.cdms.core.inbox.domain.InboxEvent;
import com.cdms.core.inbox.domain.InboxStatus;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

@Component
public class InboxEventRowMapper
        implements RowMapper<InboxEvent> {

    private final ObjectMapper objectMapper;

    public InboxEventRowMapper(
            ObjectMapper objectMapper
    ) {
        this.objectMapper = objectMapper;
    }

    @Override
    public InboxEvent mapRow(
            ResultSet rs,
            int rowNum
    ) throws SQLException {

        String result = rs.getString(
                "processing_result"
        );

        return new InboxEvent(
                rs.getLong("id"),
                rs.getInt("product_id"),
                rs.getLong("source_version"),
                IngestionSource.valueOf(
                        rs.getString("ingestion_source")
                ),
                rs.getString("content_hash"),
                readProduct(rs.getString("payload")),
                readInstant(rs, "source_updated_at"),
                InboxStatus.valueOf(
                        rs.getString("status")
                ),
                result == null
                        ? null
                        : ProcessingResult.valueOf(result),
                rs.getInt("attempt_count"),
                readInstant(rs, "next_retry_at"),
                rs.getString("last_error"),
                readInstant(rs, "received_at"),
                readInstant(rs, "processed_at")
        );
    }

    private ProductDto readProduct(
            String payload
    ) throws SQLException {

        try {

            return objectMapper.readValue(
                    payload,
                    ProductDto.class
            );

        } catch (JsonProcessingException exception) {

            throw new SQLException(
                    "Unable to deserialize inbox payload",
                    exception
            );
        }
    }

    private Instant readInstant(
            ResultSet rs,
            String column
    ) throws SQLException {

        OffsetDateTime value = rs.getObject(
                column,
                OffsetDateTime.class
        );

        return value == null
                ? null
                : value.toInstant();
    }
}