package com.cdms.core.change.normalization;

import org.springframework.stereotype.Component;

import com.cdms.contract.product.ProductDto;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.ObjectWriter;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;

@Component
public class CanonicalProductSerializer {

    private final ProductNormalizer normalizer;

    private final ObjectWriter writer;

    public CanonicalProductSerializer(
            ProductNormalizer normalizer
    ) {

        this.normalizer = normalizer;

        this.writer = JsonMapper.builder()
                .enable(
                        MapperFeature.SORT_PROPERTIES_ALPHABETICALLY
                )
                .enable(
                        SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS
                )
                .disable(
                        SerializationFeature.INDENT_OUTPUT
                )
                .serializationInclusion(
                        JsonInclude.Include.ALWAYS
                )
                .build()
                .writerFor(ProductDto.class);
    }

    public String serialize(ProductDto product) {

        ProductDto normalized =
                normalizer.normalize(product);

        try {

            return writer.writeValueAsString(
                    normalized
            );

        } catch (JsonProcessingException exception) {

            throw new CanonicalProductException(
                    "Failed to serialize canonical product",
                    exception
            );
        }
    }
}