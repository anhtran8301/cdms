package com.cdms.core.ingestion.inventory;

import java.net.URI;
import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation
        .Validated;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

@Validated
@ConfigurationProperties(prefix = "cdms.inventory")
public record InventoryClientProperties(

        @NotNull
        URI baseUrl,

        @NotNull
        Duration connectTimeout,

        @NotNull
        Duration readTimeout,

        @Min(1)
        @Max(1000)
        int pageSize

) {

    public InventoryClientProperties {

        if (baseUrl == null
                || baseUrl.getHost() == null
                || (!"http".equalsIgnoreCase(baseUrl.getScheme())
                && !"https".equalsIgnoreCase(baseUrl.getScheme()))) {

            throw new IllegalArgumentException(
                    "Inventory base URL must be a valid HTTP URL"
            );
        }

        if (connectTimeout == null
                || connectTimeout.isZero()
                || connectTimeout.isNegative()) {

            throw new IllegalArgumentException(
                    "Connect timeout must be positive"
            );
        }

        if (readTimeout == null
                || readTimeout.isZero()
                || readTimeout.isNegative()) {

            throw new IllegalArgumentException(
                    "Read timeout must be positive"
            );
        }
    }
}